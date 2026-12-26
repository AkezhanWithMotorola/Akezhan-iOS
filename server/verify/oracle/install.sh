#!/usr/bin/env bash
# Верификация AkeHook на своём сервере (Ubuntu, например Oracle Cloud).
#   sudo bash install.sh           поставить или обновить
#   sudo bash install.sh remove    убрать службы (данные и ключи останутся)
# Всё лежит в /opt/akehook-verify, данные в /var/lib/akehook-verify, ключи в /etc/akehook-verify.env.
# Чужие службы, пакеты и сохранённые правила файрвола скрипт не меняет.
set -euo pipefail

NODE=22.21.1
CADDY=2.10.2
REPO=AkezhanWithMotorola/Akezhan-iOS
REF=${REF:-main}
HOME_DIR=/opt/akehook-verify
DATA=/var/lib/akehook-verify
KEYS=/etc/akehook-verify.env
WHO=akehook-verify
UNITS=/etc/systemd/system

say() { printf '\n\033[1m%s\033[0m\n' "$*"; }
stop() { printf '\n\033[31m%s\033[0m\n' "$*" >&2; exit 1; }

[ "$(id -u)" = 0 ] || stop "Запусти через sudo: sudo bash $0"
command -v systemctl >/dev/null || stop "Нужен сервер с systemd (Ubuntu подходит)."

if [ "${1:-}" = remove ]; then
  systemctl disable --now akehook-caddy.service akehook-verify.service 2>/dev/null || true
  rm -f "$UNITS/akehook-caddy.service" "$UNITS/akehook-verify.service"
  systemctl daemon-reload
  say "Службы убраны. Данные остались в $DATA, ключи в $KEYS."
  exit 0
fi

case "$(uname -m)" in
  x86_64) NARCH=x64 CARCH=amd64 ;;
  aarch64 | arm64) NARCH=arm64 CARCH=arm64 ;;
  *) stop "Неизвестный процессор: $(uname -m)" ;;
esac

# Сначала проверки: пока они не прошли, на сервере ничего не меняется.
for tool in curl tar sha256sum ss iptables openssl; do command -v "$tool" >/dev/null || stop "Нет программы $tool. Поставь её: sudo apt install curl tar iproute2 iptables openssl"; done
if ! systemctl is-active --quiet akehook-caddy.service; then
  BUSY=$(ss -Hltnp '( sport = :80 or sport = :443 )' || true)
  [ -z "$BUSY" ] || stop "Порт 80 или 443 уже занят другой программой, я её не трогаю:
$BUSY
Пришли этот текст Claude."
fi
if ! systemctl is-active --quiet akehook-verify.service; then
  [ -z "$(ss -Hltn '( sport = :8787 )' || true)" ] || stop "Порт 8787 уже занят другой программой, я её не трогаю."
fi

IP=${IP:-$(curl -4 -fsS -m 10 https://api.ipify.org || true)}
[[ $IP =~ ^[0-9]{1,3}(\.[0-9]{1,3}){3}$ ]] || stop "Не узнал внешний адрес сервера. Запусти так: sudo IP=адрес bash $0"
SITE=${SITE:-${IP//./-}.sslip.io}

if [ ! -f "$KEYS" ]; then
  say "Ключи спрошу один раз. Они останутся только на этом сервере. При вводе их не видно, это нормально."
  read -rsp "OWNER_KEY, ключ автора (от 16 знаков): " OWNER_KEY; echo
  [ "${#OWNER_KEY}" -ge 16 ] || stop "Ключ короче 16 знаков. Запусти ещё раз."
  read -rsp "BOT_TOKEN, токен бота из @BotFather (можно пропустить, Enter): " BOT_TOKEN; echo
  for v in "$OWNER_KEY" "$BOT_TOKEN"; do case "$v" in *[\"\'\\\$\ ]*) stop "В ключе не должно быть пробелов, кавычек, \\ и \$." ;; esac; done
  [ -z "$BOT_TOKEN" ] || [[ $BOT_TOKEN =~ ^[0-9]+:[A-Za-z0-9_-]{30,}$ ]] || stop "Это не похоже на токен бота: он выглядит как 123456:ABC…"
  (umask 077; printf 'OWNER_KEY=%s\nBOT_TOKEN=%s\nSITE_SECRET=%s\nSTORE_FILE=%s\nSITE_URL=%s\nPORT=8787\n' \
    "$OWNER_KEY" "$BOT_TOKEN" "$(openssl rand -hex 32)" "$DATA/store.json" "https://$SITE" > "$KEYS")
fi

WORK=$(mktemp -d)
trap 'rm -rf -- "$WORK"' EXIT

say "Скачиваю Node.js, Caddy и сайт"
N=node-v$NODE-linux-$NARCH.tar.gz
C=caddy_${CADDY}_linux_$CARCH.tar.gz
curl -fsSL -o "$WORK/$N" "https://nodejs.org/dist/v$NODE/$N"
curl -fsSL -o "$WORK/node.sums" "https://nodejs.org/dist/v$NODE/SHASUMS256.txt"
curl -fsSL -o "$WORK/$C" "https://github.com/caddyserver/caddy/releases/download/v$CADDY/$C"
curl -fsSL -o "$WORK/caddy.sums" "https://github.com/caddyserver/caddy/releases/download/v$CADDY/caddy_${CADDY}_checksums.txt"
curl -fsSL -o "$WORK/site.tar.gz" "https://codeload.github.com/$REPO/tar.gz/$REF"
(cd "$WORK" && grep " $N\$" node.sums | sha256sum -c --quiet && grep " $C\$" caddy.sums | sha512sum -c --quiet) || stop "Скачанный файл повреждён, ничего не ставлю."

mkdir "$WORK/node" "$WORK/caddy" "$WORK/site"
tar xzf "$WORK/$N" -C "$WORK/node" --strip-components=1
tar xzf "$WORK/$C" -C "$WORK/caddy" caddy
tar xzf "$WORK/site.tar.gz" -C "$WORK/site" --strip-components=1 --wildcards '*/server/verify/*'
(cd "$WORK/site/server/verify" && "$WORK/node/bin/node" --test >"$WORK/test.log" 2>&1) || { tail -30 "$WORK/test.log"; stop "Проверка сайта не прошла, ничего не ставлю."; }

say "Ставлю в $HOME_DIR"
id "$WHO" >/dev/null 2>&1 || useradd --system --home-dir "$DATA" --shell /usr/sbin/nologin "$WHO"
install -d -m 755 "$HOME_DIR" "$HOME_DIR/bin" "$HOME_DIR/site"
install -d -m 700 -o "$WHO" -g "$WHO" "$DATA" "$DATA/caddy"
install -m 755 "$WORK/node/bin/node" "$HOME_DIR/bin/node.new" && mv "$HOME_DIR/bin/node.new" "$HOME_DIR/bin/node"
install -m 755 "$WORK/caddy/caddy" "$HOME_DIR/bin/caddy.new" && mv "$HOME_DIR/bin/caddy.new" "$HOME_DIR/bin/caddy"
cp -r "$WORK/site/server/verify/api" "$WORK/site/server/verify/lib" "$WORK/site/server/verify/oracle" "$WORK/site/server/verify/package.json" "$HOME_DIR/site/"

cat > "$HOME_DIR/Caddyfile" <<EOF
{
	admin off
}
$SITE {
	reverse_proxy 127.0.0.1:8787 {
		header_up X-Real-IP {remote_host}
	}
	header {
		X-Content-Type-Options nosniff
		X-Frame-Options DENY
		Referrer-Policy no-referrer
		X-Robots-Tag noindex
		-Server
	}
}
EOF

SAFE="NoNewPrivileges=true
ProtectSystem=strict
ProtectHome=true
PrivateTmp=true
ReadWritePaths=$DATA
MemoryMax=300M
Restart=always
RestartSec=5"

cat > "$UNITS/akehook-verify.service" <<EOF
[Unit]
Description=AkeHook: badges and the bot
After=network-online.target
Wants=network-online.target

[Service]
User=$WHO
EnvironmentFile=$KEYS
ExecStart=$HOME_DIR/bin/node $HOME_DIR/site/oracle/serve.js
$SAFE

[Install]
WantedBy=multi-user.target
EOF

# Порты открыты, пока служба работает; сохранённые правила файрвола остаются как были.
RULE="INPUT -p tcp -m multiport --dports 80,443 -m comment --comment akehook-verify -j ACCEPT"
IPT=$(command -v iptables)
cat > "$UNITS/akehook-caddy.service" <<EOF
[Unit]
Description=AkeHook: HTTPS for the badges
After=network-online.target akehook-verify.service
Wants=network-online.target

[Service]
User=$WHO
Environment=XDG_DATA_HOME=$DATA/caddy XDG_CONFIG_HOME=$DATA/caddy
ExecStartPre=+/bin/sh -c '$IPT -C $RULE 2>/dev/null || $IPT -I $RULE'
ExecStart=$HOME_DIR/bin/caddy run --config $HOME_DIR/Caddyfile --adapter caddyfile
ExecStopPost=+/bin/sh -c '$IPT -D $RULE 2>/dev/null || true'
AmbientCapabilities=CAP_NET_BIND_SERVICE
$SAFE

[Install]
WantedBy=multi-user.target
EOF

# Бот слушает только один адрес. Прежний адрес убираю, только если это наш сайт на Vercel.
TOKEN=$(sed -n 's/^BOT_TOKEN=//p' "$KEYS")
if [ -n "$TOKEN" ]; then
  # Адрес с токеном идёт через файл настроек curl, чтобы его не было видно в списке программ.
  tg() { curl -fsS -m 15 -K - <<<"url = \"https://api.telegram.org/bot$TOKEN/$1\""; }
  if tg getWebhookInfo | grep -q 'akehook-verify\.vercel\.app'; then tg deleteWebhook >/dev/null && echo "Бот отключён от Vercel."; fi
fi

systemctl daemon-reload
systemctl enable --quiet akehook-verify.service akehook-caddy.service
systemctl restart akehook-verify.service akehook-caddy.service

say "Жду сертификат HTTPS (до минуты)"
for _ in $(seq 1 20); do
  if curl -fsS -m 5 -o /dev/null "https://$SITE/"; then
    say "Готово. Адрес сервера: https://$SITE"
    echo "Напиши его Claude: он встроит адрес в приложение."
    exit 0
  fi
  sleep 3
done
systemctl --no-pager --lines=0 status akehook-verify.service akehook-caddy.service || true
stop "Службы поставлены, но https://$SITE пока не открывается.
Скорее всего, в Oracle Cloud закрыты порты 80 и 443: Networking → Virtual cloud networks → твоя сеть → Security Lists →
Default → Add Ingress Rules: Source 0.0.0.0/0, TCP, Destination Port 80,443. Потом запусти эту команду ещё раз."
