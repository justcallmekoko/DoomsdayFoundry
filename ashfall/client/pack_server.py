"""Offer the built ZIP to one disposable loopback test profile."""
import hashlib
import struct
import threading
from http.server import BaseHTTPRequestHandler, HTTPServer


def offer(lab,client,port,pack):
    data=pack.read_bytes()

    class Download(BaseHTTPRequestHandler):
        def do_GET(self):
            if self.path!='/resources.zip':
                self.send_error(404)
                return
            self.send_response(200)
            self.send_header('Content-Type','application/zip')
            self.send_header('Content-Length',str(len(data)))
            self.end_headers()
            self.wfile.write(data)
            self.server.downloaded=True

    host=HTTPServer(('127.0.0.1',0),Download)
    host.downloaded=False
    threading.Thread(target=host.serve_forever,daemon=True).start()
    with (lab/'server.properties').open('a') as f:
        f.write(f'resource-pack=http://127.0.0.1:{host.server_port}/resources.zip\n')
        f.write(f'resource-pack-sha1={hashlib.sha1(data).hexdigest()}\n')
    # One servers.dat entry for this test world only. Leave real profiles untouched.
    def string(s):
        return struct.pack('>H',len(s))+s.encode('ascii')
    entry=(b'\x08'+string('name')+string('Gallery')+
           b'\x08'+string('ip')+string(f'127.0.0.1:{port}')+
           b'\x01'+string('acceptTextures')+b'\x01\x00')
    (client/'servers.dat').write_bytes(b'\x0a\0\0\x09'+string('servers')+b'\x0a\0\0\0\x01'+entry+b'\0')
    return host
