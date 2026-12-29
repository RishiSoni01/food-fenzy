#!/usr/bin/env python3
"""Save test credentials locally without echoing secrets or changing other settings."""
from pathlib import Path
import getpass
import os
import re
import secrets

root = Path(__file__).resolve().parent.parent
path = root / '.env'
if not path.exists():
    raise SystemExit('Run scripts/setup.sh first to configure the local database.')
key_id = input('Razorpay TEST key ID (rzp_test_...): ').strip()
key_secret = getpass.getpass('Razorpay TEST key secret (hidden): ').strip()
if not re.fullmatch(r'rzp_test_[A-Za-z0-9]+', key_id):
    raise SystemExit('Only a valid test key ID is accepted. Live mode is disabled.')
if not re.fullmatch(r'[A-Za-z0-9_-]+', key_secret):
    raise SystemExit('The key secret is missing or has unexpected characters.')
updates = {'PAYMENTS_ENABLED': 'true', 'RAZORPAY_KEY_ID': key_id,
           'RAZORPAY_KEY_SECRET': key_secret}
existing = path.read_text().splitlines()
# Preserve a configured webhook secret when updating API keys.
hook = next((line.split('=', 1)[1] for line in existing
             if line.startswith('RAZORPAY_WEBHOOK_SECRET=')), '')
if not hook:
    updates['RAZORPAY_WEBHOOK_SECRET'] = secrets.token_hex(32)
lines = [line for line in existing if line.split('=', 1)[0] not in updates]
lines.extend(f'{key}={value}' for key, value in updates.items())
temporary = path.with_name('.env.payments.tmp')
fd = os.open(temporary, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
with os.fdopen(fd, 'w') as output:
    output.write('\n'.join(lines) + '\n')
os.chmod(temporary, 0o600)
os.replace(temporary, path)
print('Test payment settings saved to .env. No credentials were printed.')
print('Read docs/PAYMENTS.md to register the webhook and restart the backend.')
