import http.server
import datetime

LOG = open("forward_test_log.txt", "a", encoding="utf-8")

class Handler(http.server.BaseHTTPRequestHandler):
    def _handle(self):
        length = int(self.headers.get('Content-Length', 0) or 0)
        body = self.rfile.read(length).decode('utf-8', 'replace') if length else ''
        line = "%s | %s %s | Content-Type: %s | body: %s" % (
            datetime.datetime.now().isoformat(timespec='seconds'),
            self.command, self.path,
            self.headers.get('Content-Type', '-'),
            body[:600],
        )
        print(line, flush=True)
        LOG.write(line + "\n")
        LOG.flush()
        resp = b'{"ok":true}'
        self.send_response(200)
        self.send_header('Content-Type', 'application/json')
        self.send_header('Content-Length', str(len(resp)))
        self.end_headers()
        self.wfile.write(resp)

    do_GET = do_POST = do_PUT = _handle

    def log_message(self, *args):
        pass

if __name__ == '__main__':
    print("test server on 0.0.0.0:9999", flush=True)
    http.server.HTTPServer(('0.0.0.0', 9999), Handler).serve_forever()
