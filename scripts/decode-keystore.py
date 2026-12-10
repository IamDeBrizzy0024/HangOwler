#!/usr/bin/env python3
"""Decode the ANDROID_KEYSTORE_BASE64 secret into a keystore file, tolerating clipboard damage.

Prints only structural facts (lengths, offsets and code points of non-Base64 characters, file magic),
never the secret itself. Exit status 1 when no interpretation produces a JKS or PKCS#12 file.
"""
import base64, binascii, os, re, sys

raw = os.environ.get("ANDROID_KEYSTORE_BASE64", "")
out = sys.argv[1]
MAGICS = {b"\xfe\xed\xfe\xed": "JKS", b"\xce\xce\xce\xce": "JCEKS"}

def kind(data: bytes):
    if data[:4] in MAGICS:
        return MAGICS[data[:4]]
    # PKCS#12 is a DER SEQUENCE: 0x30 then a long-form length (0x82 / 0x81 / 0x83)
    if len(data) > 4 and data[0] == 0x30 and data[1] in (0x80, 0x81, 0x82, 0x83, 0x84):
        return "PKCS12"
    return None

print(f"secret length {len(raw)} chars")
strays = [(i, hex(ord(c))) for i, c in enumerate(raw) if not re.match(r"[A-Za-z0-9+/=\s\-_]", c)]
print(f"characters outside Base64/Base64url/whitespace: {len(strays)} (index, code point): {strays[:10]}")
print(f"whitespace characters: {sum(c.isspace() for c in raw)}; '-' or '_' present: {('-' in raw) or ('_' in raw)}; '=' count: {raw.count('=')}")

def clean(text: str) -> str:
    text = text.replace("-", "+").replace("_", "/")
    return re.sub(r"[^A-Za-z0-9+/]", "", text)

def decode(text: str):
    text = text + "=" * (-len(text) % 4)
    try:
        return base64.b64decode(text, validate=False)
    except (binascii.Error, ValueError):
        return None

body = clean(raw)
candidates = []
# A keystore always starts with a recognisable header, so also try starting at the first occurrence of one
# (base64 of a PKCS#12 SEQUENCE header is "MII", of a JKS header "/u3+7Q"); this skips pasted command text.
for marker in ("MII", "/u3+7Q"):
    at = body.find(marker)
    if at > 0:
        candidates.append((f"start at the {marker!r} header found at offset {at}", body[at:]))
for lead in range(0, 9):
    for trail in range(0, 5):
        piece = body[lead:len(body) - trail if trail else None]
        candidates.append((f"drop {lead} leading / {trail} trailing characters", piece))
tried = 0
for label, piece in candidates:
    data = decode(piece)
    tried += 1
    if not data:
        continue
    k = kind(data)
    if k is None:
        # double encoding: the decoded bytes are themselves Base64 text
        try:
            inner = decode(clean(data.decode("ascii")))
        except UnicodeDecodeError:
            inner = None
        if inner and kind(inner):
            data, k, label = inner, kind(inner), label + " and decoded twice"
    if k:
        open(out, "wb").write(data)
        print(f"decoded a {k} keystore of {len(data)} bytes using: {label}")
        sys.exit(0)
first = decode(body) or b""
print(f"no interpretation produced a keystore (default decode: {len(first)} bytes, first bytes {first[:4].hex()}, tried {tried} variants)")
sys.exit(1)
