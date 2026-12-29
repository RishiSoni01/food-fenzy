#!/usr/bin/env python3
"""Manage the optional temporary webhook-only Cloudflare tunnel for local tests."""
from pathlib import Path
import json
import os
import re
import signal
import subprocess
import sys
import time

ROOT = Path(__file__).resolve().parent.parent
STATE = ROOT / '.tooling/payment-webhook-runtime.json'
LOG = ROOT / '.tooling/payment-webhook-tunnel.log'
BINARY = ROOT / '.tooling/cloudflared'
RELAY = ROOT / 'scripts/payment-webhook-relay.py'

def ours(pid, executable):
    try:
        return str(executable).encode() in Path(f'/proc/{pid}/cmdline').read_bytes()
    except (FileNotFoundError, PermissionError):
        return False

def stop(state):
    for key, executable in [('tunnel_pid', BINARY), ('relay_pid', RELAY)]:
        pid = state.get(key)
        if pid and ours(pid, executable):
            os.kill(pid, signal.SIGTERM)
    STATE.unlink(missing_ok=True)

state = json.loads(STATE.read_text()) if STATE.exists() else {}
command = sys.argv[1] if len(sys.argv) == 2 else 'status'
if command == 'stop':
    stop(state)
    print('Stopped the local webhook tunnel and relay. Razorpay delivery needs a running tunnel.')
elif command == 'status':
    running = all(state.get(k) and ours(state[k], p)
                  for k, p in [('tunnel_pid', BINARY), ('relay_pid', RELAY)])
    print('Running' if running else 'Stopped')
    if running and state.get('url'):
        print(state['url'] + '/api/v1/payments/webhook')
elif command == 'start':
    if state and all(state.get(k) and ours(state[k], p)
                     for k, p in [('tunnel_pid', BINARY), ('relay_pid', RELAY)]):
        print('Already running:', state.get('url', 'URL is still being assigned'))
        raise SystemExit(0)
    if not BINARY.is_file():
        raise SystemExit('Install the official cloudflared Linux binary at .tooling/cloudflared first. See docs/PAYMENTS.md.')
    stop(state)
    os.umask(0o077)
    with (ROOT / '.tooling/payment-webhook-relay.log').open('w') as relay_log:
        relay = subprocess.Popen([sys.executable, '-u', str(RELAY)], cwd=ROOT,
                                 stdin=subprocess.DEVNULL, stdout=relay_log,
                                 stderr=subprocess.STDOUT, start_new_session=True)
    time.sleep(0.4)
    if relay.poll() is not None:
        raise SystemExit('Relay could not start; inspect .tooling/payment-webhook-relay.log.')
    with LOG.open('w') as tunnel_log:
        tunnel = subprocess.Popen([str(BINARY), 'tunnel', '--no-autoupdate',
                                  '--protocol', 'http2', '--url', 'http://127.0.0.1:8099'], cwd=ROOT,
                                  stdin=subprocess.DEVNULL, stdout=tunnel_log,
                                  stderr=subprocess.STDOUT, start_new_session=True)
    state = {'relay_pid': relay.pid, 'tunnel_pid': tunnel.pid}
    STATE.write_text(json.dumps(state))
    for _ in range(50):
        match = re.search(r'https://[a-z0-9-]+\.trycloudflare\.com', LOG.read_text())
        if match:
            state['url'] = match.group(0)
            STATE.write_text(json.dumps(state))
            print('Temporary webhook URL:', state['url'] + '/api/v1/payments/webhook')
            print('Keep this computer and Docker running. Restarting the tunnel changes its URL.')
            break
        if tunnel.poll() is not None:
            stop(state)
            raise SystemExit('Tunnel did not start; inspect .tooling/payment-webhook-tunnel.log.')
        time.sleep(1)
    else:
        stop(state)
        raise SystemExit('Tunnel startup timed out; no tunnel left running.')
else:
    raise SystemExit('Usage: python3 scripts/webhook-tunnel.py start|status|stop')
