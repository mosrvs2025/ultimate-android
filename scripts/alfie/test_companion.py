import json
import threading
import unittest
from http.client import HTTPConnection
from unittest.mock import patch
import companion


class BridgeTest(unittest.TestCase):
    def test_contract(self):
        with companion.make_server("local", 0) as server:
            threading.Thread(target=server.serve_forever, daemon=True).start()
            self.addCleanup(server.shutdown)

            def ask(prompt, key=server.token, path="/ask"):
                client = HTTPConnection(*server.server_address, timeout=3)
                client.request("POST", path, json.dumps(dict(prompt=prompt)),
                               {"Authorization": "Bearer " + key, "Content-Type": "application/json"})
                response = client.getresponse()
                result = response.status, json.loads(response.read())["message"]
                client.close()
                return result

            with patch.object(companion, "generate", return_value="hello") as run:
                self.assertEqual(ask("hi", "wrong")[0], 401)
                self.assertEqual(ask("hi", path="/exec")[0], 400)
                self.assertEqual(ask(" ")[0], 400)
                self.assertEqual(ask("x"*1201)[0], 400)
                run.assert_not_called()
                self.assertEqual(ask("hola"), (200, "hello"))
                run.assert_called_once_with("local", "hola")
                run.side_effect = OSError()
                self.assertEqual(ask("hi")[0], 503)
                self.assertEqual(ask("hi")[0], 503)
