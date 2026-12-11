#!/usr/bin/env python3
"""Generate HangOwler's short in-chat sounds (same synthesized owl voice as the notification hoot).

owl_chat_in.wav  - soft single "hoo" played when a message arrives while the chat is open.
owl_chat_out.wav - tiny rising blip played when a message is sent.

Usage: create-owl-chat-sounds.py [output_dir]
"""
import math
import struct
import sys
import wave
from pathlib import Path

out_dir = Path(sys.argv[1] if len(sys.argv) > 1 else "native-android/app/src/main/res/raw")
out_dir.mkdir(parents=True, exist_ok=True)
rate = 44100


def render(name, length, f_start, f_end, amplitude, harmonics):
    samples = []
    count = int(rate * length)
    for i in range(count):
        u = i / count
        t = i / rate
        # Analytic phase for a smooth glide from f_start to f_end.
        phase = 2.0 * math.pi * (f_start * t + 0.5 * (f_end - f_start) * t * t / length)
        envelope = (math.sin(math.pi * u) ** 1.4) * (1.0 - math.exp(-40.0 * u))
        tone = sum(weight * math.sin((n + 1) * phase + n * 0.3) for n, weight in enumerate(harmonics))
        value = math.tanh(amplitude * envelope * tone * 1.4)
        samples.append(struct.pack("<h", max(-32768, min(32767, int(value * 32767)))))
    path = out_dir / name
    with wave.open(str(path), "wb") as audio:
        audio.setnchannels(1)
        audio.setsampwidth(2)
        audio.setframerate(rate)
        audio.writeframes(b"".join(samples))
    print(f"Created {path}: {length:.2f}s")


render("owl_chat_in.wav", 0.42, 560.0, 430.0, 0.42, (1.0, 0.28, 0.08))
render("owl_chat_out.wav", 0.16, 520.0, 700.0, 0.30, (1.0, 0.18))
