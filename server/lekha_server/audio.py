"""Tidy a recording before the speech model hears it. The original file is never changed.

Recordings of a call played on laptop speakers have the user's own voice loud and the other
people faint. The speech model does better when voices are about equally loud and when long
stretches of hiss are silent, so this:

1. evens out the loudness of speech (a gentle lift for quiet passages, a trim for loud ones),
2. mutes long silences (the length stays the same, so the time marks in the transcript and the
   moments the user marked still line up), and
3. keeps peaks below clipping.

It needs numpy and nothing else.
"""
import logging
import wave
from pathlib import Path

import numpy as np

log = logging.getLogger("lekha.audio")

SAMPLE_RATE = 16000
FRAME = 320  # 20 ms
TARGET_DB = -20.0  # loudness of speech after tidying, relative to full scale
MAX_LIFT_DB = 24.0
MAX_CUT_DB = 6.0
SILENCE_MARGIN_DB = 6.0  # how far above the noise floor counts as sound
# Never treat anything above this as silence, even in a noisy room: a faint voice from a laptop
# speaker is around -50 dB, and muting it is worse than leaving some hiss in.
SILENCE_CEILING_DB = -55.0
ALL_QUIET_DB = -70.0  # a recording whose loudest frame is below this is left alone
MIN_SILENCE_SECONDS = 1.0
KEEP_SECONDS = 0.15  # left untouched at each edge of a silence, so words are not clipped
WINDOW_SECONDS = 0.5
CEILING = 0.95


def read_wav(path) -> np.ndarray:
    """16-bit mono WAV to float samples in -1..1."""
    with wave.open(str(path), "rb") as f:
        if f.getsampwidth() != 2:
            raise ValueError("expected 16-bit audio")
        channels = f.getnchannels()
        data = np.frombuffer(f.readframes(f.getnframes()), dtype="<i2").astype(np.float32) / 32768.0
    if channels > 1:
        data = data.reshape(-1, channels).mean(axis=1)
    return data


def write_wav(path, samples: np.ndarray) -> None:
    pcm = (np.clip(samples, -1.0, 1.0) * 32767.0).round().astype("<i2")
    with wave.open(str(path), "wb") as f:
        f.setnchannels(1)
        f.setsampwidth(2)
        f.setframerate(SAMPLE_RATE)
        f.writeframes(pcm.tobytes())


def _db(power: np.ndarray) -> np.ndarray:
    return 10.0 * np.log10(np.maximum(power, 1e-12))


def _frame_db(samples: np.ndarray) -> np.ndarray:
    count = len(samples) // FRAME
    if count == 0:
        return np.zeros(0, dtype=np.float32)
    frames = samples[: count * FRAME].reshape(count, FRAME)
    return _db((frames ** 2).mean(axis=1))


def _threshold(frame_db: np.ndarray) -> float:
    """Frames quieter than this count as silence."""
    return min(float(np.percentile(frame_db, 10)) + SILENCE_MARGIN_DB, SILENCE_CEILING_DB)


def _silent_frames(frame_db: np.ndarray) -> np.ndarray:
    return frame_db < _threshold(frame_db)


def mute_silences(samples: np.ndarray) -> np.ndarray:
    """Zero the middle of every silence of at least MIN_SILENCE_SECONDS. Length is unchanged."""
    out = samples.copy()
    db = _frame_db(samples)
    if len(db) == 0 or db.max() < ALL_QUIET_DB:
        return out
    silent = _silent_frames(db)
    need = int(MIN_SILENCE_SECONDS * SAMPLE_RATE / FRAME)
    keep = int(KEEP_SECONDS * SAMPLE_RATE / FRAME)
    start = None
    for i in range(len(silent) + 1):
        quiet = i < len(silent) and silent[i]
        if quiet and start is None:
            start = i
        elif not quiet and start is not None:
            if i - start >= need:
                out[(start + keep) * FRAME: (i - keep) * FRAME] = 0.0
            start = None
    return out


def even_out_loudness(samples: np.ndarray) -> np.ndarray:
    """Bring each stretch of speech towards TARGET_DB, changing the gain smoothly."""
    window = int(WINDOW_SECONDS * SAMPLE_RATE)
    count = len(samples) // window
    if count == 0:
        return samples.copy()
    windows = samples[: count * window].reshape(count, window)
    level = _db((windows ** 2).mean(axis=1))
    floor = _threshold(_frame_db(samples))
    gains = np.zeros(count, dtype=np.float64)
    previous = 0.0
    for i in range(count):
        if level[i] < floor:
            gains[i] = previous  # no speech here: keep the gain, so hiss is not pumped up
            continue
        wanted = float(np.clip(TARGET_DB - level[i], -MAX_CUT_DB, MAX_LIFT_DB))
        # Quieter is followed at once, louder only gradually, so a loud word is not clipped.
        previous = wanted if wanted < previous else previous + 0.5 * (wanted - previous)
        gains[i] = previous
    centres = (np.arange(count) + 0.5) * window
    curve_db = np.interp(np.arange(len(samples)), centres, gains)
    return samples * np.power(10.0, curve_db / 20.0).astype(np.float32)


def limit(samples: np.ndarray) -> np.ndarray:
    """Round off peaks so nothing goes past CEILING."""
    knee = 0.8
    magnitude = np.abs(samples)
    over = magnitude > knee
    out = samples.copy()
    room = CEILING - knee
    out[over] = np.sign(samples[over]) * (knee + room * np.tanh((magnitude[over] - knee) / room))
    return out


def clean(samples: np.ndarray) -> np.ndarray:
    if len(samples) == 0:
        return samples
    return limit(even_out_loudness(mute_silences(samples)))


def prepare(path: str) -> str:
    """The path of a tidied copy of the recording, next to it. If anything goes wrong, the
    original's path, so a bad file never stops the queue. The original is left as it was."""
    try:
        source = Path(path)
        target = source.with_name(source.stem + ".clean.wav")
        write_wav(target, clean(read_wav(source)))
        return str(target)
    except Exception as error:  # noqa: BLE001
        log.warning("could not tidy %s: %s", Path(path).name, type(error).__name__)
        return path
