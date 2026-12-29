"""Run a command against a brand new private local cluster, then dispose of it."""
import os
from pathlib import Path
import secrets
import socket
import subprocess
import sys
import tempfile


def free_port():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return str(sock.getsockname()[1])


def run(*args):
    subprocess.run(args, check=True, timeout=45)


if __name__ == "__main__":
    binaries = Path(subprocess.check_output(["pg_config", "--bindir"], text=True).strip())
    with tempfile.TemporaryDirectory(prefix="ippre-", dir="/tmp") as tmp:
        data = Path(tmp, "data")
        password = secrets.token_urlsafe(32)
        pwfile = Path(tmp, "pw")
        pwfile.write_text(password)
        port = free_port()
        run(binaries / "initdb", "-D", data, "-A", "scram-sha-256", "-U", "ippre",
            "--pwfile", pwfile, "--locale=C", "-E", "UTF8")
        pwfile.unlink()
        ctl = (binaries / "pg_ctl", "-D", data, "-w", "-t", "30")
        run(*ctl, "-l", Path(tmp, "postgres.log"), "-o", f"-h 127.0.0.1 -k {tmp} -p {port}", "start")
        try:
            env = {k: v for k, v in os.environ.items()
                   if not k.startswith(("SPRING_", "SERVER_", "IPPRE_", "PG"))}
            env.update(IPPRE_PASSWORD=password, IPPRE_PORT=port,
                       SPRING_CONFIG_LOCATION="classpath:/", SERVER_ADDRESS="127.0.0.1")
            subprocess.run([binaries / "createdb", "-h", "127.0.0.1", "-p", port, "-U", "ippre",
                            "ippre"], env=dict(env, PGPASSWORD=password), check=True, timeout=20)
            sys.exit(subprocess.call(sys.argv[1:], env=env))
        finally:
            run(*ctl, "stop", "-m", "fast")
