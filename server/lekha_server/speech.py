"""Speech models behind one interface. Picking another model is a change to `speech_model` in the config.

A model is loaded when there is work and freed when the queue is empty (see worker.py), so the
Mac's memory is free the rest of the time.
"""
import gc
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


def load(config) -> Transcriber:
    if config.speech_model == "tara":
        return Tara(config.model_folder)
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
