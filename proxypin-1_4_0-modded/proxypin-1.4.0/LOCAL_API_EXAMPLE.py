# Minimal receiver for the captures ProxyPin posts to http://127.0.0.1:5003/
# Run:  python3 LOCAL_API_EXAMPLE.py     (e.g. in Termux)
from http.server import BaseHTTPRequestHandler, HTTPServer
import json

class H(BaseHTTPRequestHandler):
    def do_POST(self):
        body = self.rfile.read(int(self.headers.get("Content-Length", 0)))
        har = json.loads(body)
        req, res = har["request"], har["response"]
        print(self.headers.get("X-ProxyPin-Phase"), req["method"], req["url"], "->", res["status"])
        self.send_response(200); self.end_headers(); self.wfile.write(b"ok")
    def log_message(self, *a): pass

HTTPServer(("127.0.0.1", 5003), H).serve_forever()
