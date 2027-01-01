"""Generate eight-second mono PCM tracks with exact integer beat periods."""
import wave
from pathlib import Path

RATE = 24000
TEMPOS = (90, 120, 150)


def generate(folder):
    folder = Path(folder)
    folder.mkdir(parents=True, exist_ok=True)
    for bpm in TEMPOS:
        period = RATE * 60 // bpm
        samples = bytearray(RATE * 8 * 2)
        for beat in range(0, RATE * 8, period):
            for i in range(240):
                value = (240 - i) * (100 if i % 48 < 24 else -100)
                offset = (beat + i) * 2
                samples[offset:offset + 2] = value.to_bytes(2, "little", signed=True)
        with wave.open(str(folder / f"{bpm}.wav"), "wb") as out:
            out.setparams((1, 2, RATE, 0, "NONE", "not compressed"))
            out.writeframes(samples)


if __name__ == "__main__":
    generate("fixtures")
