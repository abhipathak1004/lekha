import json
import tempfile
import unittest
from dataclasses import replace
from pathlib import Path

from fastapi.testclient import TestClient

from lekha_server import db, notes, speech, worker
from lekha_server.app import create_app
from lekha_server.config import Config

WAV = b"RIFF" + b"\0" * 100
GOOD = {"summary": "S", "decisions": ["D"], "actions": [{"task": "T", "owner": "Me", "due": "2026-12-16"}],
        "open_questions": []}


class Fake:
    name = "fake"
    closed = False

    def close(self):
        Fake.closed = True


class ServerTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        base = Path(self.dir.name)
        self.config = replace(Config(token="secret"), delete_audio_after=True)
        type(self.config).data = property(lambda _: base)  # keep test files in the temp folder
        self.jobs = db.Jobs(base / "jobs.sqlite")
        self.client = TestClient(create_app(self.config, self.jobs))
        self.auth = {"Authorization": "Bearer secret"}

    def tearDown(self):
        self.dir.cleanup()

    def test_needs_token(self):
        self.assertEqual(self.client.get("/v1/health").status_code, 401)
        self.assertEqual(self.client.get("/v1/health", headers={"Authorization": "Bearer nope"}).status_code, 401)
        self.assertEqual(self.client.get("/v1/health", headers=self.auth).status_code, 200)

    def test_hello_proves_knowledge_of_the_token(self):
        import hashlib
        import hmac
        answer = self.client.get("/v1/hello", params={"nonce": "abcdefgh12345678"})
        self.assertEqual(answer.status_code, 200)
        expected = hmac.new(b"secret", b"abcdefgh12345678", hashlib.sha256).hexdigest()
        self.assertEqual(answer.json()["proof"], expected)
        self.assertEqual(self.client.get("/v1/hello", params={"nonce": "short"}).status_code, 400)

    def test_only_home_and_tailscale_addresses_get_in(self):
        from lekha_server.app import create_app as make
        app = make(self.config, self.jobs)
        for host, code in [("192.168.88.7", 200), ("100.101.102.103", 200), ("10.1.2.3", 200),
                           ("fd7a:115c:a1e0::1", 200), ("::ffff:192.168.1.9", 200),
                           ("8.8.8.8", 403), ("2001:db8::1", 403), ("172.32.0.1", 403)]:
            with self.subTest(host=host):
                client = TestClient(app, client=(host, 5000))
                self.assertEqual(client.get("/v1/hello", params={"nonce": "abcdefgh12345678"}).status_code, code)

    def test_upload_is_idempotent_and_checked(self):
        first = self.client.put("/v1/recordings/2026-12-15_100000", content=WAV, headers=self.auth)
        self.assertEqual(first.status_code, 202)
        self.assertEqual(first.json()["status"], "queued")
        again = self.client.put("/v1/recordings/2026-12-15_100000", content=WAV, headers=self.auth)
        self.assertEqual(again.json()["status"], "queued")
        self.assertEqual(len(self.jobs.with_status("queued")), 1)
        self.assertEqual(self.client.put("/v1/recordings/bad id!", content=WAV, headers=self.auth).status_code, 400)
        self.assertEqual(self.client.put("/v1/recordings/x1", content=b"not audio", headers=self.auth).status_code, 400)

    def test_worker_loads_then_frees_and_writes_notes(self):
        self.client.put("/v1/recordings/2026-12-15_100000", content=WAV, headers=self.auth)
        loaded = []
        Fake.closed = False
        moved = worker.run_once(
            self.config, self.jobs,
            loader=lambda c: loaded.append(1) or Fake(),
            writer=lambda t, d, today, m: GOOD,
            transcribe=lambda model, path: "[00:00] hello")
        self.assertEqual(moved, 2)
        self.assertEqual(loaded, [1])
        self.assertTrue(Fake.closed)
        done = self.client.get("/v1/results", headers=self.auth).json()["results"]
        self.assertEqual(done[0]["status"], "done")
        self.assertIn("- [ ] T | owner: Me | due: 2026-12-16", done[0]["notes_text"])
        self.assertEqual(done[0]["transcript"], "[00:00] hello")
        # Audio is removed once it is transcribed.
        self.assertFalse(Path(self.dir.name, "audio", "2026-12-15_100000.wav").exists())

    def test_project_context_reaches_the_notes_writer(self):
        self.client.put("/v1/recordings/2026-12-15_120000", content=WAV, headers=self.auth)
        reply = self.client.put("/v1/recordings/2026-12-15_120000/context", headers=self.auth,
                                json={"project": "Atlas", "context": "Atlas is the billing rewrite. Priya leads QA."})
        self.assertEqual(reply.status_code, 204)
        seen = []

        def writer(t, d, today, m, **extra):
            seen.append(extra)
            return GOOD

        worker.run_once(self.config, self.jobs, loader=lambda c: Fake(), writer=writer,
                        transcribe=lambda model, path: "[00:00] hello")
        self.assertEqual(seen, [{"project": "Atlas", "context": "Atlas is the billing rewrite. Priya leads QA."}])

    def test_context_needs_the_token_and_a_good_id(self):
        body = {"project": "Atlas", "context": "x"}
        self.assertEqual(self.client.put("/v1/recordings/a1/context", json=body).status_code, 401)
        self.assertEqual(self.client.put("/v1/recordings/bad id!/context", headers=self.auth, json=body).status_code, 400)

    def test_prompt_marks_the_background_as_not_said_in_the_meeting(self):
        from lekha_server import notes
        plain = notes.prompt("[00:00] hi", "2026-12-15", "2026-12-16")
        self.assertNotIn("PROJECT BACKGROUND", plain)
        with_context = notes.prompt("[00:00] hi", "2026-12-15", "2026-12-16", "Atlas", "About billing")
        self.assertIn("About billing", with_context)
        self.assertIn("never turn it into a decision", with_context)

    def test_apex_nan_is_retried_as_hindi_then_treated_as_silence(self):
        calls = []

        def run(language, strict):
            calls.append((language, strict))
            return "nan" if language == "en" else "kaise ho"

        self.assertEqual(speech.decode_with_retries(run), ("kaise ho", False))
        self.assertEqual(calls, [("en", False), ("hi", False)])
        self.assertEqual(speech.decode_with_retries(lambda language, strict: "nan"), ("", True))
        self.assertEqual(speech.decode_with_retries(lambda language, strict: "Nan "), ("", True))

    def test_apex_stuck_chunk_is_retried_strictly(self):
        stuck = "nahin " * 40
        seen = []

        def run(language, strict):
            seen.append(strict)
            return "fine now" if strict else stuck

        self.assertEqual(speech.decode_with_retries(run), ("fine now", False))
        self.assertEqual(seen, [False, True])
        self.assertTrue(speech.looks_stuck(stuck))
        self.assertFalse(speech.looks_stuck("so based on this if there are any changes we just update the schema in the notebook"))

    def test_model_folder_follows_the_speech_model(self):
        self.assertTrue(Config(token="t").model_folder.endswith("models/tara"))
        self.assertTrue(Config(token="t", speech_model="apex").model_folder.endswith("hindi2hinglish-apex"))
        self.assertEqual(Config(token="t", speech_model="apex", model_folder="/x").model_folder, "/x")

    def test_speech_model_names(self):
        with self.assertRaises(ValueError):
            speech.load(replace(self.config, speech_model="nope"))

    def test_model_not_loaded_when_idle(self):
        calls = []
        worker.run_once(self.config, self.jobs, loader=lambda c: calls.append(1))
        self.assertEqual(calls, [])

    def test_failed_notes_keep_the_transcript(self):
        self.client.put("/v1/recordings/2026-12-15_110000", content=WAV, headers=self.auth)

        def broken(*args):
            raise RuntimeError("boom")

        worker.run_once(self.config, self.jobs, loader=lambda c: Fake(), writer=broken,
                        transcribe=lambda model, path: "[00:00] hi")
        row = self.client.get("/v1/results", headers=self.auth).json()["results"][0]
        self.assertEqual(row["status"], "failed")
        self.assertEqual(row["transcript"], "[00:00] hi")

    def test_recover_requeues_interrupted_work(self):
        self.jobs.add("a1", "", "p")
        self.jobs.update("a1", status=db.TRANSCRIBING)
        self.jobs.recover()
        self.assertEqual(self.jobs.get("a1")["status"], "queued")


class NotesTest(unittest.TestCase):
    def test_render_matches_the_apps_format(self):
        text = notes.render(GOOD)
        self.assertTrue(text.startswith("LEKHA-NOTES v1\n## Summary\nS\n## Decisions\n- D\n## Action Items\n"))
        self.assertIn("## Open Questions\n- none", text)

    def test_parse_reads_structured_output_or_text(self):
        self.assertEqual(notes.parse_reply(json.dumps({"structured_output": GOOD}))["summary"], "S")
        self.assertEqual(notes.parse_reply(json.dumps({"result": "```json\n" + json.dumps(GOOD) + "\n```"}))["summary"], "S")
        with self.assertRaises(RuntimeError):
            notes.parse_reply(json.dumps({"is_error": True}))
        with self.assertRaises(RuntimeError):
            notes.parse_reply(json.dumps({"structured_output": {"summary": "x"}}))

    def test_day_of(self):
        self.assertEqual(worker.day_of("2026-12-09_193704", "2026-12-15"), "2026-12-09")
        self.assertEqual(worker.day_of("abc", "2026-12-15"), "2026-12-15")


if __name__ == "__main__":
    unittest.main()
