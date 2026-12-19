"""Speech models behind one interface. Picking another model is a change to `speech_model` and `model_folder` in the config.

A model is loaded when there is work and freed when the queue is empty (see worker.py), so the
Mac's memory is free the rest of the time.
"""
import gc
import logging
from typing import Protocol

SAMPLE_RATE = 16000
CHUNK_SECONDS = 28


class Transcriber(Protocol):
    name: str

    def transcribe(self, samples) -> str:
        """16 kHz mono float samples, at most about 30 seconds, to text."""

    def close(self) -> None:
        """Free the model's memory."""


class Tara:
    """Trelis/tara: Whisper large-v3 tuned for Hindi and Hinglish, run with Transformers."""

    name = "tara"

    def __init__(self, folder: str):
        import torch
        from transformers import WhisperForConditionalGeneration, WhisperProcessor

        self.torch = torch
        self.device = "mps" if torch.backends.mps.is_available() else "cpu"
        self.dtype = torch.float16 if self.device == "mps" else torch.float32
        self.processor = WhisperProcessor.from_pretrained(folder)
        self.model = WhisperForConditionalGeneration.from_pretrained(folder, torch_dtype=self.dtype).to(self.device)
        tk = self.processor.tokenizer
        ids = [tk.convert_tokens_to_ids(t) for t in
               ("<|startoftranscript|>", "<|hi|>", "<|mixedcode|>", "<|transcribe|>", "<|notimestamps|>")]
        self.start = ids

    def transcribe(self, samples) -> str:
        feats = self.processor(samples, sampling_rate=SAMPLE_RATE, return_tensors="pt").input_features
        feats = feats.to(self.device, self.dtype)
        with self.torch.no_grad():
            start = self.torch.tensor([self.start], device=self.device)
            out = self.model.generate(input_features=feats, decoder_input_ids=start, max_new_tokens=440)
        return self.processor.tokenizer.decode(out[0], skip_special_tokens=True).strip()

    def close(self) -> None:
        torch = self.torch
        self.model = None
        self.processor = None
        gc.collect()
        if self.device == "mps":
            torch.mps.empty_cache()


# "nan" is what the Oriserve models write for a stretch they take to be no speech (it comes from their
# training data, not from a numeric error: the same text comes out in full precision).
EMPTY_MARK = "nan"


def looks_stuck(text: str) -> bool:
    """True when a chunk is one short phrase said over and over, the way greedy decoding gets stuck."""
    import zlib

    words = text.lower().split()
    if len(words) < 12:
        return False
    triples = {}
    for i in range(len(words) - 2):
        key = tuple(words[i:i + 3])
        triples[key] = triples.get(key, 0) + 1
    raw = text.encode("utf-8")
    return max(triples.values()) > 6 or len(raw) / len(zlib.compress(raw)) > 3.0


def decode_with_retries(run) -> tuple[str, bool]:
    """`run(language, strict)` returns the model's text for one chunk. Returns (text, heard_nothing).

    - A "nan" answer is tried again as Hindi; if it is still "nan" the chunk is treated as silence.
    - A stuck answer is tried again with a stronger repeat penalty.
    """
    text = run("en", False)
    if text.strip().lower() == EMPTY_MARK:
        text = run("hi", False)
        if text.strip().lower() == EMPTY_MARK:
            return "", True
    if looks_stuck(text):
        again = run("en", True)
        if again.strip().lower() != EMPTY_MARK and not looks_stuck(again):
            text = again
    return text, False


class Apex:
    """Oriserve/Whisper-Hindi2Hinglish-Apex: Whisper large-v3 that writes Hindi speech in Latin letters
    (Hinglish) and English as English. Same Transformers route as Tara."""

    name = "apex"

    def __init__(self, folder: str):
        import torch
        from transformers import WhisperForConditionalGeneration, WhisperProcessor

        self.torch = torch
        self.device = "mps" if torch.backends.mps.is_available() else "cpu"
        self.dtype = torch.float16 if self.device == "mps" else torch.float32
        self.processor = WhisperProcessor.from_pretrained(folder)
        self.model = WhisperForConditionalGeneration.from_pretrained(folder, torch_dtype=self.dtype).to(self.device)
        self.model.generation_config.max_length = None  # max_new_tokens below is the limit
        self.silent_chunks = 0
        self.chunks = 0

    def _run(self, feats, language: str, strict: bool) -> str:
        # Greedy decoding on its own can repeat one phrase for the whole chunk; these settings stop that.
        # The strict pair is the retry for a chunk that still got stuck.
        penalty, ngram = (1.2, 3) if strict else (1.05, 5)
        with self.torch.no_grad():
            out = self.model.generate(
                input_features=feats, language=language, task="transcribe", max_new_tokens=440,
                repetition_penalty=penalty, no_repeat_ngram_size=ngram)
        return self.processor.tokenizer.decode(out[0], skip_special_tokens=True).strip()

    def transcribe(self, samples) -> str:
        feats = self.processor(samples, sampling_rate=SAMPLE_RATE, return_tensors="pt").input_features
        feats = feats.to(self.device, self.dtype)
        text, silent = decode_with_retries(lambda language, strict: self._run(feats, language, strict))
        self.chunks += 1
        self.silent_chunks += silent
        return text

    def close(self) -> None:
        # Counts only, never any text.
        logging.getLogger("lekha.speech").info(
            "apex: %d chunks, %d heard as silence", self.chunks, self.silent_chunks)
        torch = self.torch
        self.model = None
        self.processor = None
        gc.collect()
        if self.device == "mps":
            torch.mps.empty_cache()


def load(config) -> Transcriber:
    if config.speech_model == "tara":
        return Tara(config.model_folder)
    if config.speech_model == "apex":
        return Apex(config.model_folder)
    raise ValueError(f"unknown speech model: {config.speech_model}")


def transcribe_file(model: Transcriber, path: str) -> str:
    """The whole recording as timestamped lines, like the app's own transcripts."""
    import librosa

    audio, _ = librosa.load(path, sr=SAMPLE_RATE, mono=True)
    step = CHUNK_SECONDS * SAMPLE_RATE
    lines = []
    for start in range(0, len(audio), step):
        chunk = audio[start:start + step]
        # Skip silence: it only invites made-up words.
        if len(chunk) < SAMPLE_RATE // 2 or float((chunk ** 2).mean()) < 1e-7:
            continue
        text = model.transcribe(chunk)
        if text:
            seconds = start // SAMPLE_RATE
            lines.append(f"[{seconds // 60:02d}:{seconds % 60:02d}] {text}")
    return "\n".join(lines)
