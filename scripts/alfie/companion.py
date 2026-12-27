"""Alfie's optional Windows companion. No shell, file access, or chat history."""
import argparse
import hmac
import json
import secrets
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.request import Request, build_opener, ProxyHandler, HTTPRedirectHandler


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def generate(model, prompt):
    payload = json.dumps(dict(model=model, prompt=prompt, stream=False,
                              options=dict(num_predict=400))).encode()
    request = Request("http://127.0.0.1:11434/api/generate", payload,
                      {"Content-Type": "application/json"})
    with build_opener(ProxyHandler({}), NoRedirect()).open(request, timeout=80) as response:
        answer = json.loads(response.read(131072))["response"]
        if not isinstance(answer, str) or not answer.strip():
            raise ValueError()
        return answer[:6000]


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def reply(self, status, message):
        body = json.dumps({"message": message}).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        self.connection.settimeout(10)
        auth = self.headers.get("Authorization", "").encode()
        if not hmac.compare_digest(auth, ("Bearer " + self.server.token).encode()):
            return self.reply(401, "Check the pairing key")
        if self.path != "/ask" or self.headers.get_content_type() != "application/json":
            return self.reply(400, "Expected a question")
        try:
            length = int(self.headers.get("Content-Length", 0))
            if not 0 < length <= 16384:
                raise ValueError()
            prompt = json.loads(self.rfile.read(length))["prompt"]
            if not isinstance(prompt, str) or not 1 <= len(prompt.strip()) <= 1200:
                raise ValueError()
        except (ValueError, TypeError, KeyError):
            return self.reply(400, "Invalid question")
        if not self.server.slot.acquire(False):
            return self.reply(429, "PC busy")
        try:
            answer = generate(self.server.model, prompt)
        except (OSError, ValueError, TypeError, KeyError):
            return self.reply(503, "Check Ollama and the installed model")
        finally:
            self.server.slot.release()
        self.reply(200, answer)


def make_server(model, port=8765):
    import threading
    server = ThreadingHTTPServer(("127.0.0.1", port), Handler)
    server.slot = threading.Lock()
    server.token = secrets.token_urlsafe(24)
    server.model = model
    return server


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("model", help="Installed local Ollama model name")
    with make_server(parser.parse_args().model) as server:
        print("Session key (private):", server.token, flush=True)
        server.serve_forever()
