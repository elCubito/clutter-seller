#!/usr/bin/env bash
# Runs inside the image as root; called by smoke-test.sh.
set -euo pipefail

apt-get update -qq
apt-get install -y -qq --no-install-recommends qemu-user python3 >/dev/null 2>&1

cat > /tmp/api.py <<'PYTHON'
import http.server, json

class Api(http.server.BaseHTTPRequestHandler):
    def do_POST(self):
        request = json.loads(self.rfile.read(int(self.headers['Content-Length'])))
        message = {'id': 'msg_1', 'type': 'message', 'role': 'assistant', 'model': request.get('model'), 'content': [],
                   'stop_reason': None, 'stop_sequence': None, 'usage': {'input_tokens': 1, 'output_tokens': 1}}
        events = [
            ('message_start', {'message': message}),
            ('content_block_start', {'index': 0, 'content_block': {'type': 'text', 'text': ''}}),
            ('content_block_delta', {'index': 0, 'delta': {'type': 'text_delta', 'text': 'pong'}}),
            ('content_block_stop', {'index': 0}),
            ('message_delta', {'delta': {'stop_reason': 'end_turn', 'stop_sequence': None}, 'usage': {'output_tokens': 1}}),
            ('message_stop', {})]
        self.send_response(200)
        self.send_header('Content-Type', 'text/event-stream')
        self.end_headers()
        for name, data in events:
            self.wfile.write(f'event: {name}\ndata: {json.dumps({"type": name, **data})}\n\n'.encode())

    def log_message(self, *args):
        pass

http.server.ThreadingHTTPServer(('127.0.0.1', 9999), Api).serve_forever()
PYTHON
python3 /tmp/api.py &
sleep 1

export HOME=/tmp/home ANTHROPIC_BASE_URL=http://127.0.0.1:9999 ANTHROPIC_API_KEY=fake
export CLAUDE_CODE_DISABLE_NONESSENTIAL_TRAFFIC=1
mkdir -p "$HOME"
cd "$HOME"
answer=$(echo ping | timeout 180 qemu-x86_64 -cpu Denverton "$(readlink -f "$(command -v claude)")" -p --output-format json --tools "" 2>/tmp/errors) \
  || { tail -20 /tmp/errors; exit 1; }
grep -q '"result":"pong"' <<< "$answer" || { echo "$answer"; exit 1; }
