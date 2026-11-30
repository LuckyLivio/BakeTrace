"""在仓库被 Git 忽略的 .env 中补齐本机演示账号的独立初始密码。"""
import os
import secrets
from pathlib import Path

path = Path(__file__).resolve().parents[1] / ".env"
if not path.exists():
    raise SystemExit("请先按照 README 从 .env.example 准备数据库配置。")
os.chmod(path, 0o600)
lines = path.read_text().splitlines()
for user in ("WAREHOUSE", "QC", "EAST", "WEST"):
    key = f"BT_{user}_PASSWORD="
    matches = [i for i, line in enumerate(lines) if line.startswith(key)]
    if not matches:
        lines.append(key + secrets.token_urlsafe(12))
    elif not lines[matches[-1]][len(key):].strip().strip("\"'"):
        lines[matches[-1]] = key + secrets.token_urlsafe(12)
path.write_text("\n".join(lines) + "\n")
print("本机初始密码已就绪。请在 .env 查看 BT_*_PASSWORD 四项。")
