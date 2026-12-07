#!/usr/bin/env python3
"""Generate HangOwler's original, synthesized two-note owl-style notification hoot."""
import math
import struct
import sys
import wave
from pathlib import Path

output = sys.argv[1] if len(sys.argv) > 1 else "hangowler_owl_hoot.wav"
Path(output).parent.mkdir(parents=True, exist_ok=True)
sample_rate = 44100
duration = 1.25
samples = []
notes = ((0.06, 0.43, 620.0, 410.0, 0.34), (0.66, 0.48, 520.0, 340.0, 0.30))
for i in range(int(sample_rate * duration)):
    t = i / sample_rate
    value = 0.0
    for start, length, high, low, amplitude in notes:
        if start <= t < start + length:
            u = (t - start) / length
            frequency = high + (low - high) * u
            # Analytic phase keeps the descending pitch smooth.
            phase = 2.0 * math.pi * (high * u + 0.5 * (low - high) * u * u / length) * length
            envelope = (math.sin(math.pi * u) ** 1.5) * (1.0 - math.exp(-22.0 * u))
            harmonics = math.sin(phase) + 0.28 * math.sin(2.0 * phase + 0.3) + 0.08 * math.sin(3.0 * phase + 0.8)
            value += amplitude * envelope * harmonics * (0.97 + 0.03 * math.sin(2.0 * math.pi * 7.0 * u))
    value = math.tanh(value * 1.5)
    samples.append(struct.pack("<h", max(-32768, min(32767, int(value * 32767)))))
with wave.open(output, "wb") as audio:
    audio.setnchannels(1)
    audio.setsampwidth(2)
    audio.setframerate(sample_rate)
    audio.writeframes(b"".join(samples))
print(f"Created {output}: {duration:.2f}s mono PCM at {sample_rate} Hz")
