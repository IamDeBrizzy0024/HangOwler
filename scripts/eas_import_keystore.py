#!/usr/bin/env python3
"""Drive the EAS Android credentials menu for upload, legacy show, or read-only download.

usage: eas_import_keystore.py upload|show|download
The download mode navigates ONLY the documented credentials.json download path.
It fails closed on unknown prompts and never selects upload, replace, delete, or generate.
"""
import os, re, sys, time
import pexpect

if len(sys.argv) != 2 or sys.argv[1] not in {"upload", "show", "download"}:
    raise SystemExit("usage: eas_import_keystore.py upload|show|download")
mode = sys.argv[1]
ANSI = re.compile(r"\x1b\[[0-9;?]*[ -/]*[@-~]|\x1b\][^\x07]*\x07")
# GitHub Actions sets CI=true, which makes EAS non-interactive; the menu needs an interactive session.
child_env = {k: v for k, v in os.environ.items() if k not in {"CI", "GITHUB_ACTIONS"}}
child_env["npm_config_loglevel"] = "error"
child_env["npm_config_update_notifier"] = "false"
child = pexpect.spawn(
    "npx", ["--yes", "eas-cli@latest", "credentials", "--platform", "android"],
    encoding="utf-8", timeout=120, dimensions=(60, 200), cwd=os.getcwd(), env=child_env
)
buf = ""
uploaded = False  # set once the upload menu option has been selected
tail = []  # last stripped output lines, kept only for bounded diagnostics

def note_tail():
    clean = ANSI.sub("", buf).replace("\r", "")
    for line in clean.splitlines():
        line = line.strip()
        if line and line[:160] not in tail:
            tail.append(line[:160])
    del tail[:-30]

def dump_tail(reason):
    # EAS output before/around menus holds no secrets, but drop anything password-like anyway.
    print("EAS_DIAG reason=" + reason + " exit=" + str(child.exitstatus) + " signal=" + str(child.signalstatus))
    for line in tail[-25:]:
        if not re.search(r"pass|secret|token|key\s*:", line, re.I):
            print("EAS_TAIL " + line)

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
    clean = ANSI.sub("", buf).replace("\r", "")
    qs = [m.start() for m in re.finditer(r"^\s*[?✔]\s.*$", clean, re.M)]
    # No prompt rendered yet (e.g. npx still installing, npm warnings): there is no menu to act on.
    return clean[qs[-1]:] if qs else ""

def options(f):
    return [line for line in f.splitlines()[1:] if line.strip() and not line.strip().startswith(("?", "✔"))]

def want(question, opts):
    q = question.lower()
    def find(pred):
        for i, option in enumerate(opts):
            if pred(option.replace("❯", "").strip().lower()):
                return i
        return None

    if "platform" in q:
        return find(lambda option: option.startswith("android"))
    if "build profile" in q:
        # NativeBeta APKs distributed through the current preview channel must use
        # the preview profile's exact signing credentials. Production currently
        # extends preview, but selecting preview avoids silently switching identity
        # if the profiles are separated later.
        return find(lambda option: option == "preview" or option.startswith("preview "))

    if mode == "download":
        # Only choose the explicitly documented download route. Never fall back
        # to a generic keystore action or any credential-writing menu option.
        download = find(lambda option: "download credentials from eas to credentials.json" in option)
        if download is not None:
            return download
        return find(lambda option: option.startswith("credentials.json:") or
                    option.startswith("credentials.json "))
    if mode == "upload":
        upload = find(lambda option: option.startswith("upload credentials from credentials.json"))
        if upload is not None:
            return upload
    return find(lambda option: option.startswith("credentials.json")) if mode == "upload" else find(lambda option: option.startswith("keystore"))

for _ in range(40):
    alive = pump()
    note_tail()
    f = frame()
    clean = ANSI.sub("", buf)

    if mode == "show":
        match = re.search(r"SHA-?256 Fingerprint\s+((?:[0-9A-Fa-f]{2}:){31}[0-9A-Fa-f]{2})", clean)
        if match:
            print("EAS_FINGERPRINT=" + match.group(1).upper())
            child.terminate(force=True)
            sys.exit(0)

    if not alive:
        break

    # A download confirmation is safe to accept; every other confirmation
    # remains fail-closed. No write-action confirmation is ever accepted.
    if re.search(r"\(Y/n\)|\(y/N\)|\(Y/N\)", f, re.I):
        if mode == "download" and "download" in f.lower() and not re.search(r"upload|replace|delete|remove|generate", f, re.I):
            child.send("y\r")
            buf = ""
            continue
        if mode == "upload" and uploaded and re.search(r"keystore|credentials|overwrite|replace|gitignore", f, re.I) \
                and not re.search(r"delete|remove|generate|new keystore", f, re.I):
            child.send("y\r")
            buf = ""
            continue
        print("Unexpected confirmation prompt; stopped without answering.")
        child.terminate(force=True)
        sys.exit(2)

    if mode == "upload" and uploaded:
        if any(line.startswith("Error:") for line in tail):
            dump_tail("EAS reported an error during upload")
            child.terminate(force=True)
            sys.exit(1)
        if f.lstrip().startswith("?") and options(f):
            dump_tail("upload step finished; EAS returned to its menu")
            child.terminate(force=True)
            sys.exit(0)
        if not alive:
            dump_tail("EAS exited after upload")
            sys.exit(0)

    opts = options(f)
    if not f.lstrip().startswith("?") or not opts:
        continue

    first = f.splitlines()[0].strip() if f.strip() else ""
    idx = want(first, opts)
    if idx is None:
        if mode == "download":
            # Emit bounded menu diagnostics (question and option labels only) so
            # parser updates can be based on the actual EAS CLI prompt. Never dump
            # the full terminal buffer, which could contain sensitive output.
            lines = [line.strip() for line in f.splitlines() if line.strip()]
            print("EAS_MENU_QUESTION=" + (lines[0][:180] if lines else "<none>"))
            for line in lines[1:16]:
                print("EAS_MENU_OPTION=" + line.replace("❯", "").strip()[:180])
            print("Unrecognized EAS menu; stopped without selecting a credential action.")
        else:
            print("No acceptable option for EAS prompt.")
        child.terminate(force=True)
        sys.exit(2)

    if mode == "upload" and opts[idx].replace("❯", "").strip().lower().startswith("upload credentials from credentials.json"):
        uploaded = True
    current = next((i for i, option in enumerate(opts) if "❯" in option), 0)
    child.send("\x1b[B" * (idx - current) if idx > current else "\x1b[A" * (current - idx))
    time.sleep(0.4)
    child.send("\r")
    buf = ""

if mode == "download":
    if os.path.exists("credentials.json"):
        print("EAS credentials menu closed; workflow will validate the downloaded files.")
        child.terminate(force=True)
        sys.exit(0)
    dump_tail("no credentials.json was produced")
    child.terminate(force=True)
    sys.exit(1)

print("EAS credentials interaction did not reach a final state.")
child.terminate(force=True)
sys.exit(1)
