#!/usr/bin/env python3
"""Drive `eas credentials` (interactive only) to upload credentials.json, or to show the stored keystore.

usage: eas_import_keystore.py upload|show
Prints only menu text and the public certificate fingerprint. Never prints credentials.json.
Fails closed on any prompt it does not recognise.
"""
import os, re, sys, time
import pexpect

mode = sys.argv[1]
ANSI = re.compile(r"\x1b\[[0-9;?]*[ -/]*[@-~]|\x1b\][^\x07]*\x07")
child = pexpect.spawn("npx", ["--yes", "eas-cli@latest", "credentials", "--platform", "android"],
                      encoding="utf-8", timeout=120, dimensions=(60, 200))
buf, shown = "", set()

def pump(seconds=4.0):
    global buf
    end = time.time() + seconds
    while time.time() < end:
        try:
            buf += child.read_nonblocking(4096, timeout=0.5)
        except pexpect.TIMEOUT:
            pass
        except pexpect.EOF:
            return False
    return True

def frame():
    text = ANSI.sub("", buf).replace("\r", "")
    qs = [m.start() for m in re.finditer(r"^\s*[?✔]\s.*$", text, re.M)]
    return text[qs[-1]:] if qs else text

def options(f):
    return [l for l in f.splitlines()[1:] if l.strip() and not l.strip().startswith(("?", "✔"))]

def want(question, opts):
    q = question.lower()
    def find(pred):
        for i, o in enumerate(opts):
            if pred(o.replace("❯", "").strip().lower()):
                return i
        return None
    if "platform" in q:
        return find(lambda o: o.startswith("android"))
    if "build profile" in q:
        return find(lambda o: o == "production")
    if mode == "upload":
        i = find(lambda o: o.startswith("upload credentials from credentials.json"))
        if i is not None:
            return i
    return find(lambda o: o.startswith("credentials.json")) if mode == "upload" else find(lambda o: o.startswith("keystore"))

for _ in range(25):
    alive = pump()
    f = frame()
    first = f.splitlines()[0].strip() if f.strip() else ""
    if mode == "show":
        m = re.search(r"SHA256 Fingerprint[^\n]*?:\s*([0-9A-Fa-f:]{95})", ANSI.sub("", buf))
        if m:
            print("EAS_FINGERPRINT=" + m.group(1).upper()); child.terminate(force=True); sys.exit(0)
    if not alive:
        break
    clean = ANSI.sub("", buf)
    if mode == "upload" and re.search(r"(uploaded|saved|updated|configured).{0,80}(credentials|keystore)", clean, re.I) \
            and "Select" not in f:
        print("UPLOAD_DONE"); child.terminate(force=True); sys.exit(0)
    if re.search(r"\(Y/n\)|\(y/N\)|\(Y/N\)", f, re.I):
        print("Unexpected confirmation prompt, refusing to answer:", first)
        child.terminate(force=True); sys.exit(2)
    opts = options(f)
    if not opts:
        continue
    key = (first, len(buf))
    idx = want(first, opts)
    if idx is None:
        print("No acceptable option for prompt:", first); child.terminate(force=True); sys.exit(2)
    cur = next((i for i, o in enumerate(opts) if "❯" in o), 0)
    print(f"prompt: {first!r} -> option {opts[idx].replace('❯','').strip()!r}")
    child.send("\x1b[B" * (idx - cur) if idx > cur else "\x1b[A" * (cur - idx))
    time.sleep(0.4)
    child.send("\r")
    buf = ""
print("Did not reach a final state"); child.terminate(force=True); sys.exit(1)
