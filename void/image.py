"""Makes the image of the container: the layers of the official Void Linux image, without manuals and languages, with the server of AkeHook in it.
python3 image.py OUT SERVER LAYER.tar.gz...   The server is built with: cargo build --release --target aarch64-unknown-linux-musl (in server/)"""
import gzip, io, os, posixpath, sys, tarfile
out, server, layers = sys.argv[1], sys.argv[2], sys.argv[3:]
SKIP = ("usr/share/man/", "usr/share/doc/", "usr/share/info/", "usr/share/locale/", "usr/share/i18n/", "usr/share/zoneinfo/right/", "var/cache/", "dev/", "proc/", "sys/", "boot/", "usr/include/", "usr/lib/pkgconfig/")
files = {}
for path in layers:
    with tarfile.open(path) as t:
        for m in t:
            name = posixpath.normpath(m.name).lstrip("/")
            if name in (".", ""):
                continue
            base, leaf = posixpath.split(name)
            if leaf == ".wh..wh..opq":
                files = {k: v for k, v in files.items() if not k.startswith(base + "/")}
                continue
            if leaf.startswith(".wh."):
                gone = posixpath.join(base, leaf[4:])
                files = {k: v for k, v in files.items() if k != gone and not k.startswith(gone + "/")}
                continue
            if name.startswith(SKIP) or m.isdev() or m.isfifo():
                continue
            files[name] = (m, t.extractfile(m).read() if m.isreg() else None)
os_release = files.get("usr/lib/os-release") or files.get("etc/os-release")
def own(name, data, mode=0o644):
    m = tarfile.TarInfo(name); m.size = len(data); m.mode = mode; files[name] = (m, data)
own("usr/bin/akehook-server", open(server, "rb").read(), 0o755)
own("etc/hostname", b"akehook\n")
own("etc/hosts", b"127.0.0.1 localhost akehook\n::1 localhost\n")
own("etc/motd", "Void Linux внутри AkeHook\n".encode())
files["etc/resolv.conf"] = None
with open(out, "wb") as f, gzip.GzipFile("", "wb", 9, f, 0) as z, tarfile.open(fileobj=z, mode="w", format=tarfile.PAX_FORMAT) as t:
    for name in sorted(files):
        if files[name] is None:
            continue
        old, data = files[name]
        m = tarfile.TarInfo(name); m.mtime = 0; m.mode = (old.mode & 0o777) | 0o600 | (0o100 if old.isdir() else 0)
        if old.isdir():
            m.type = tarfile.DIRTYPE
        elif old.issym():
            m.type, m.linkname = tarfile.SYMTYPE, old.linkname
        elif old.islnk():
            # Apps on Android may not make hard links.
            m.type, m.linkname = tarfile.SYMTYPE, posixpath.relpath(posixpath.normpath(old.linkname).lstrip("/"), posixpath.dirname(name) or ".")
        else:
            m.size = len(data)
        t.addfile(m, io.BytesIO(data) if data is not None and m.isreg() else None)
print(out, len(files), "files,", os.path.getsize(out) >> 10, "KB;", os_release and os_release[1] and os_release[1].decode().splitlines()[0])
