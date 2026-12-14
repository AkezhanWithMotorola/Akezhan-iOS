import hmac
import re
"""Private LorMusic HTTP API and DJ render worker behind Caddy HTTP/3.

The browser and application use the same authenticated API. Caddy terminates
TLS/QUIC; this process binds only to loopback and never fetches arbitrary URLs.
"""
import argparse
import base64
import hashlib
import hmac
import json
import os
import shutil
import sqlite3
import subprocess
import time
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlsplit

ROOT = Path(os.environ.get('LORMUSIC_ROOT', '/srv/lormusic'))
WORKER_UNIT = 'lormusic-dj-worker.service'
MAX_UPLOAD = 30 * 1024 * 1024


def verify_basic(header, username, stored):
    if not header or not header.startswith('Basic '):
        return False
    try:
        supplied = base64.b64decode(header[6:], validate=True).decode('utf-8')
        supplied_user, password = supplied.split(':', 1)
        salt_hex, expected_hex = stored.split(':', 1)
        actual = hashlib.pbkdf2_hmac('sha256', password.encode(),
                                     bytes.fromhex(salt_hex), 600000)
        return (hmac.compare_digest(supplied_user, username) and
                hmac.compare_digest(actual, bytes.fromhex(expected_hex)))
    except (ValueError, UnicodeError):
        return False


def allowed_action(unit, action):
    return unit == WORKER_UNIT and action in ('start', 'stop')


def mix_plan(a_duration, b_duration, possible_cues):
    """Keep both complete tracks; place B's early structural entry near A's end."""
    if min(a_duration, b_duration) < 20:
        raise ValueError('Both songs need at least 20 seconds')
    early = [float(t) for t in possible_cues if 6 <= float(t) <= 24]
    cue = early[0] if early else 8.
    overlap = min(a_duration*.4, b_duration*.4, max(10., min(28., cue+4)))
    entry = a_duration-overlap
    return {'b_cue': cue, 'overlap': overlap, 'b_entry': entry,
            'total_duration': a_duration+b_duration-overlap,
            'a_fade_start': max(0., a_duration-8.)}


def ffmpeg_command(a, b, output, plan):
    entry = round(plan['b_entry']*1000)
    cue = plan['b_cue']
    change = max(4., cue-2.)
    a_end = plan['a_fade_start']
    fade_a = max(.1, plan['b_entry']+plan['overlap']-a_end)
    graph = (
        f'[0:a]aresample=44100,afade=t=out:st={a_end:.3f}:d={fade_a:.3f}[a];'
        '[1:a]aresample=44100,asplit=2[bls][bfs];'
        f'[bls]lowpass=f=450,afade=t=in:st=0:d=4,'
        f'afade=t=out:st={change:.3f}:d=4,adelay={entry}|{entry}[bl];'
        f'[bfs]afade=t=in:st={change:.3f}:d=4,'
        f'adelay={entry}|{entry}[bf];'
        '[a][bl][bf]amix=inputs=3:duration=longest:normalize=0,'
        'alimiter=limit=0.9,loudnorm=I=-14:TP=-1.5:LRA=10[out]')
    return ['ffmpeg', '-nostdin', '-y', '-hide_banner', '-loglevel', 'error',
            '-threads', '1', '-i', str(a), '-i', str(b),
            '-filter_complex', graph, '-map', '[out]', '-t',
            f"{plan['total_duration']:.3f}", '-c:a', 'libmp3lame',
            '-b:a', '192k', str(output)]


def paths():
    return {'tracks': ROOT/'private/tracks', 'mixes': ROOT/'private/mixes',
            'db': ROOT/'private/catalog.db',
            'cues': ROOT/'models/local-song-cues.json'}


def connect():
    db = sqlite3.connect(str(paths()['db']), timeout=15)
    db.row_factory = sqlite3.Row
    db.execute('PRAGMA journal_mode=WAL')
    db.executescript('''CREATE TABLE IF NOT EXISTS tracks (
        id TEXT PRIMARY KEY, name TEXT NOT NULL, path TEXT NOT NULL,
        duration REAL NOT NULL, size INTEGER NOT NULL);
        CREATE TABLE IF NOT EXISTS jobs (
        id TEXT PRIMARY KEY, a TEXT NOT NULL, b TEXT NOT NULL,
        status TEXT NOT NULL, plan TEXT, error TEXT, output TEXT,
        created REAL NOT NULL);''')
    return db


def probe_audio(path):
    result = subprocess.run(['ffprobe', '-v', 'error', '-select_streams', 'a:0',
                             '-show_entries', 'format=duration', '-of', 'json',
                             str(path)], capture_output=True, text=True,
                            timeout=30, check=True)
    duration = float(json.loads(result.stdout)['format']['duration'])
    if not 20 <= duration <= 1800:
        raise ValueError('Supported song length: 20–1800 seconds')
    return duration


def add_track(path, name=None):
    path = Path(path).resolve()
    if paths()['tracks'].resolve() not in path.parents:
        raise ValueError('Track outside private library')
    if path.suffix.lower() not in ('.mp3', '.wav', '.flac', '.m4a'):
        raise ValueError('Unsupported audio extension')
    duration = probe_audio(path)
    digest = hashlib.sha256()
    with path.open('rb') as stream:
        for block in iter(lambda: stream.read(1024*1024), b''):
            digest.update(block)
    track_id = digest.hexdigest()[:24]
    display = (name or path.name)[:160]
    with connect() as db:
        db.execute('INSERT OR REPLACE INTO tracks VALUES (?,?,?,?,?)',
                   (track_id, display, str(path), duration, path.stat().st_size))
    return {'id': track_id, 'name': display, 'duration': duration}


def cue_times(name):
    source = paths()['cues']
    if source.is_file():
        for row in json.loads(source.read_text()):
            if row['name'] == name:
                return row.get('top_teacher_times', [])
    return []


def get_track(db, track_id):
    row = db.execute('SELECT * FROM tracks WHERE id=?', (track_id,)).fetchone()
    if row is None:
        raise ValueError('Unknown track')
    path = Path(row['path']).resolve()
    if paths()['tracks'].resolve() not in path.parents or not path.is_file():
        raise ValueError('Track file is unavailable')
    return row


def claim_job():
    db = connect()
    try:
        db.execute('BEGIN IMMEDIATE')
        job = db.execute("SELECT * FROM jobs WHERE status='queued' "
                         'ORDER BY created LIMIT 1').fetchone()
        if job:
            db.execute("UPDATE jobs SET status='running' WHERE id=?", (job['id'],))
        db.commit()
        return dict(job) if job else None
    finally:
        db.close()


def work_once():
    job = claim_job()
    if not job:
        return False
    output = paths()['mixes']/(job['id']+'.mp3')
    try:
        with connect() as db:
            a, b = get_track(db, job['a']), get_track(db, job['b'])
        plan = mix_plan(a['duration'], b['duration'], cue_times(b['name']))
        command = ffmpeg_command(a['path'], b['path'], output, plan)
        subprocess.run(command, check=True, timeout=2400, capture_output=True)
        if output.stat().st_size < 100_000:
            raise RuntimeError('Rendered mix is unexpectedly short')
        with connect() as db:
            db.execute("UPDATE jobs SET status='done', plan=?, output=? WHERE id=?",
                       (json.dumps(plan), str(output), job['id']))
    except Exception as exc:
        output.unlink(missing_ok=True)
        with connect() as db:
            db.execute("UPDATE jobs SET status='failed', error=? WHERE id=?",
                       (str(exc)[:500], job['id']))
    return True


def service_rows():
    result = subprocess.run(['systemctl', 'list-units', '--type=service', '--all',
                             '--no-pager', '--plain', '--no-legend'],
                            capture_output=True, text=True, timeout=10, check=True)
    rows = []
    for line in result.stdout.splitlines():
        fields = line.strip().split(None, 4)
        if len(fields) == 5 and fields[0].endswith('.service'):
            rows.append({'unit': fields[0], 'active': fields[2],
                         'description': fields[4],
                         'controllable': fields[0] == WORKER_UNIT})
    return rows


class Handler(BaseHTTPRequestHandler):
    server_version = 'LorMusic/0.1'

    def json_response(self, code, payload):
        body = json.dumps(payload, ensure_ascii=False).encode()
        self.send_response(code)
        self.send_header('Content-Type', 'application/json; charset=utf-8')
        self.send_header('Content-Length', str(len(body)))
        self.send_header('Cache-Control', 'no-store')
        self.end_headers()
        self.wfile.write(body)

    def authenticated(self):
        route = urlsplit(self.path).path
        mix_path = re.fullmatch(r'/api/mixes/[a-f0-9]{32}(?:/audio)?', route)
        permitted = (
            (self.command == 'GET' and (route == '/api/tracks' or mix_path is not None))
            or (self.command == 'POST' and route in {'/api/tracks/upload', '/api/mixes'})
        )
        header = self.headers.get('Authorization', '')
        token_hash = os.environ.get('LORMUSIC_MIX_TOKEN_SHA256', '')
        if permitted and token_hash and header.startswith('Bearer '):
            actual = hashlib.sha256(header[7:].encode('utf-8')).hexdigest()
            if hmac.compare_digest(actual, token_hash):
                return True
        user = os.environ.get('LORMUSIC_ADMIN_USER', '')
        stored = os.environ.get('LORMUSIC_ADMIN_HASH', '')
        if user and stored and verify_basic(self.headers.get('Authorization'), user, stored):
            return True
        self.send_response(401)
        self.send_header('WWW-Authenticate', 'Basic realm="LorMusic"')
        self.send_header('Content-Length', '0')
        self.end_headers()
        return False

    def read_body(self, maximum):
        size = int(self.headers.get('Content-Length', '-1'))
        if size < 0 or size > maximum:
            raise ValueError('Invalid content length')
        return self.rfile.read(size)

    def do_GET(self):
        target = urlsplit(self.path).path
        if target == '/healthz':
            return self.json_response(200, {'status': 'ok'})
        if not self.authenticated():
            return
        try:
            if target == '/':
                body = (Path(__file__).parent/'panel.html').read_bytes()
                self.send_response(200)
                self.send_header('Content-Type', 'text/html; charset=utf-8')
                self.send_header('Content-Length', str(len(body)))
                self.send_header('Cache-Control', 'no-store')
                self.end_headers()
                self.wfile.write(body)
            elif target == '/api/tracks':
                with connect() as db:
                    rows = [dict(row) for row in db.execute(
                        'SELECT id,name,duration,size FROM tracks ORDER BY name')]
                self.json_response(200, {'tracks': rows})
            elif target == '/api/services':
                self.json_response(200, {'services': service_rows()})
            elif target.startswith('/api/mixes/'):
                parts = target.split('/')
                job_id = parts[3] if len(parts) >= 4 else ''
                with connect() as db:
                    job = db.execute('SELECT * FROM jobs WHERE id=?', (job_id,)).fetchone()
                if not job:
                    return self.json_response(404, {'error': 'Unknown job'})
                if len(parts) == 5 and parts[4] == 'audio':
                    if job['status'] != 'done':
                        return self.json_response(409, {'error': 'Mix not ready'})
                    audio = Path(job['output'])
                    if audio.parent.resolve() != paths()['mixes'].resolve():
                        return self.json_response(500, {'error': 'Invalid output path'})
                    self.send_response(200)
                    self.send_header('Content-Type', 'audio/mpeg')
                    self.send_header('Content-Length', str(audio.stat().st_size))
                    self.send_header('Content-Disposition', 'inline; filename="lormusic-mix.mp3"')
                    self.end_headers()
                    with audio.open('rb') as stream:
                        shutil.copyfileobj(stream, self.wfile)
                else:
                    self.json_response(200, {key: job[key] for key in
                                             ('id', 'status', 'error', 'plan')})
            else:
                self.json_response(404, {'error': 'Not found'})
        except Exception as exc:
            self.json_response(500, {'error': str(exc)[:200]})

    def do_POST(self):
        if not self.authenticated():
            return
        url = urlsplit(self.path)
        target = url.path
        try:
            if target == '/api/tracks/upload':
                name = parse_qs(url.query).get('name', ['upload.mp3'])[0]
                suffix = Path(name).suffix.lower()
                if suffix not in ('.mp3', '.wav', '.flac', '.m4a'):
                    raise ValueError('Unsupported audio extension')
                body = self.read_body(MAX_UPLOAD)
                track_id = hashlib.sha256(body).hexdigest()[:24]
                destination = paths()['tracks']/(track_id+suffix)
                temp = destination.with_suffix(destination.suffix+'.part')
                temp.write_bytes(body)
                try:
                    probe_audio(temp)
                    temp.replace(destination)
                    self.json_response(201, add_track(destination, name))
                finally:
                    temp.unlink(missing_ok=True)
            elif target == '/api/mixes':
                request = json.loads(self.read_body(8192))
                with connect() as db:
                    get_track(db, request['track_a'])
                    get_track(db, request['track_b'])
                    queued = db.execute("SELECT COUNT(*) FROM jobs WHERE status IN "
                                        "('queued','running')").fetchone()[0]
                    if queued >= 3:
                        return self.json_response(429, {'error': 'Render queue is full'})
                    job_id = uuid.uuid4().hex
                    db.execute('INSERT INTO jobs (id,a,b,status,created) VALUES (?,?,?,?,?)',
                               (job_id, request['track_a'], request['track_b'],
                                'queued', time.time()))
                self.json_response(202, {'id': job_id, 'status': 'queued'})
            elif target.startswith('/api/services/'):
                parts = target.split('/')
                if len(parts) != 5 or not allowed_action(parts[3], parts[4]):
                    return self.json_response(403, {'error': 'Service action not allowed'})
                subprocess.run(['sudo', '-n', 'systemctl', parts[4], parts[3]],
                               check=True, timeout=20, capture_output=True)
                self.json_response(200, {'unit': parts[3], 'action': parts[4]})
            else:
                self.json_response(404, {'error': 'Not found'})
        except (ValueError, KeyError, json.JSONDecodeError) as exc:
            self.json_response(400, {'error': str(exc)[:200]})
        except Exception as exc:
            self.json_response(500, {'error': str(exc)[:200]})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('command', choices=('serve', 'worker', 'import-library'))
    args = parser.parse_args()
    os.umask(0o077)
    for name in ('tracks', 'mixes'):
        paths()[name].mkdir(parents=True, exist_ok=True)
    with connect():
        pass
    if args.command == 'import-library':
        for path in sorted(paths()['tracks'].glob('*')):
            if path.is_file() and path.suffix.lower() in ('.mp3', '.wav', '.flac', '.m4a'):
                print(add_track(path), flush=True)
    elif args.command == 'worker':
        while True:
            if not work_once():
                time.sleep(2)
    else:
        server = ThreadingHTTPServer(('127.0.0.1', 8766), Handler)
        server.serve_forever()


if __name__ == '__main__':
    main()
