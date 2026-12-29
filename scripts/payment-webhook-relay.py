#!/usr/bin/env python3
"""Optional localhost relay: exposes only the signed payment webhook, never the app."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.request import Request, urlopen
from urllib.error import HTTPError, URLError

PATH = '/api/v1/payments/webhook'

class Handler(BaseHTTPRequestHandler):
    def log_message(self, *_):
        pass  # Do not log webhook bodies, signatures or payment identifiers.

    def do_POST(self):
        if self.path != PATH:
            self.send_error(404)
            return
        try:
            length = int(self.headers.get('Content-Length', '0'))
        except ValueError:
            length = 0
        if length <= 0 or length > 131072:
            self.send_error(413)
            return
        self.connection.settimeout(15)
        data = self.rfile.read(length)
        headers = {'Content-Type': 'application/json'}
        for name in ['X-Razorpay-Signature', 'X-Razorpay-Event-Id']:
            if self.headers.get(name):
                headers[name] = self.headers[name]
        request = Request('http://127.0.0.1:8080' + PATH,
                          data=data, headers=headers, method='POST')
        try:
            with urlopen(request, timeout=20) as response:
                status = response.status
        except HTTPError as error:
            status = error.code
        except (URLError, TimeoutError):
            status = 503
        self.send_response(status)
        self.send_header('Content-Length', '0')
        self.end_headers()

if __name__ == '__main__':
    print('Webhook-only relay: http://127.0.0.1:8099' + PATH)
    print('No public tunnel has been started. Ctrl+C stops the relay.')
    server = ThreadingHTTPServer(('127.0.0.1', 8099), Handler)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        server.server_close()
