"""启动本机独立 BakeTrace 演示栈，并通过业务 API 准备样例。"""
import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import time
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.request import ProxyHandler, Request, build_opener

from demo_config import PASSWORD_KEYS, ensure_config

ROOT = Path(__file__).resolve().parents[1]
STATE = ROOT / ".baketrace-demo"
CONFIG = STATE / ".env"
PROJECT = "baketrace-demo-" + hashlib.sha256(os.fsencode(str(ROOT))).hexdigest()[:12]


def require_docker():
    if not shutil.which("docker"):
        raise RuntimeError("请安装带 Compose 的 Docker Desktop 或 Docker Engine。")
    for args, hint in [
        (["docker", "compose", "version"], "请启用 Docker Compose 插件。"),
        (["docker", "info", "--format", "{{.ServerVersion}}"], "请启动 Docker Desktop 或本机 Docker Engine。"),
    ]:
        try:
            result = subprocess.run(args, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=20)
        except subprocess.TimeoutExpired:
            raise RuntimeError(hint) from None
        if result.returncode:
            raise RuntimeError(hint)


def locked(file):
    # 系统释放文件锁，即使进程被中断，下一次启动也能继续。
    try:
        if os.name == "nt":
            import msvcrt
            file.seek(0)
            msvcrt.locking(file.fileno(), msvcrt.LK_NBLCK, 1)
        else:
            import fcntl
            fcntl.flock(file.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
    except OSError as error:
        raise RuntimeError("该目录已有启动或停止操作正在执行，请稍后重试。") from error


def compose_environment(port):
    credentials = {}
    for line in CONFIG.read_text(encoding="utf-8").splitlines():
        key, separator, value = line.partition("=")
        if separator and key in ("DB_USER", *PASSWORD_KEYS):
            credentials[key] = value.strip().strip("'\"")
    if not all(credentials.get(key) for key in ("DB_USER", *PASSWORD_KEYS)):
        raise RuntimeError("演示配置缺少数据库账号或密码，请检查 " + str(CONFIG))
    no_proxy = ",".join(filter(None, (os.getenv("no_proxy"), os.getenv("NO_PROXY"), "127.0.0.1,localhost")))
    return dict(os.environ, **credentials, DEMO_PORT=str(port), API_BASE=f"http://127.0.0.1:{port}/api",
                PYTHONIOENCODING="utf-8", NO_PROXY=no_proxy, no_proxy=no_proxy)


def wait_for_login(env):
    opener = build_opener(ProxyHandler({}))
    payload = json.dumps({"username": "warehouse", "password": env["BT_WAREHOUSE_PASSWORD"]}).encode()
    request = Request(env["API_BASE"] + "/auth/login", data=payload, headers={"Content-Type": "application/json"})
    deadline = time.monotonic() + 150
    while time.monotonic() < deadline:
        try:
            with opener.open(request, timeout=4) as response:
                if json.load(response).get("role") == "WAREHOUSE":
                    return
        except HTTPError as error:
            if error.code not in (401, 502, 503, 504):
                raise RuntimeError(f"登录接口返回 HTTP {error.code}。") from error
        except (URLError, TimeoutError, ConnectionError):
            pass
        time.sleep(1)
    raise RuntimeError("Java 登录接口未在 150 秒内就绪，请检查容器日志及演示凭据后重试。")


def run(args):
    if args.stop and not CONFIG.is_file():
        print("此目录尚未建立独立演示环境。")
        return
    require_docker()
    STATE.mkdir(mode=0o700, exist_ok=True)
    with (STATE / "run.lock").open("a+b") as lock:
        locked(lock)
        if not args.stop:
            ensure_config(CONFIG, "DB_USER=baketrace\n")
        env = compose_environment(args.port)
        command = ["docker", "compose", "--project-name", PROJECT, "--env-file", str(CONFIG),
                   "-f", str(ROOT / "compose.demo.yaml")]
        if args.stop:
            subprocess.run(command + ["stop"], cwd=ROOT, env=env, check=True)
            print("演示服务已停止，数据卷与本机凭据已保留。")
            return
        print("正在构建并启动 MySQL、Java 后端和网页。首次启动需要联网下载依赖。", flush=True)
        subprocess.run(command + ["up", "--build", "-d", "--wait"], cwd=ROOT, env=env, check=True)
        print("正在等待 Java 登录接口并准备样例…", flush=True)
        wait_for_login(env)
        output = subprocess.check_output([sys.executable, str(ROOT / "scripts" / "prepare-demo.py"),
                                          "--prefix", args.prefix], cwd=ROOT, env=env, encoding="utf-8")
        sample = json.loads(output)
        print(f"打开 http://127.0.0.1:{args.port}/")
        print(f"账号 warehouse（仓管）、qc（品控）、east（东店）、west（西店）。密码见 {CONFIG} 的 BT_*_PASSWORD。")
        lots = sample["lots"]
        print(f"调查 {sample['investigationId']}，投诉批号 {lots['CR01']} 和 {lots['CK02']}。")
        print(f"间接影响链 {lots['B17']} → {lots['F03']} → {lots['CA03']}，同款正常批号 {lots['CA04']}。")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--prefix", default="DEMO-", help="本轮样例的批号前缀，默认 DEMO-")
    parser.add_argument("--port", type=int, default=5175, help="本机网页端口，默认 5175")
    parser.add_argument("--stop", action="store_true", help="停止该目录对应的演示服务，保留数据")
    options = parser.parse_args()
    if not re.fullmatch(r"[A-Za-z0-9_-]{0,24}", options.prefix):
        parser.error("前缀最多 24 个英文字母、数字、下划线或短横线")
    if not 1 <= options.port <= 65535:
        parser.error("端口须在 1 到 65535 之间")
    try:
        run(options)
    except (RuntimeError, OSError, subprocess.CalledProcessError) as error:
        raise SystemExit(f"启动工具：{error}") from None
