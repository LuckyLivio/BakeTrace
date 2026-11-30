"""为原生开发环境建立 .env，保留已有的数据库和登录密码。"""
from pathlib import Path
from demo_config import ensure_config

root = Path(__file__).resolve().parents[1]
ensure_config(root / ".env", (root / ".env.example").read_text(encoding="utf-8"))
print("本机配置已就绪。数据库密码及四项 BT_*_PASSWORD 登录密码在仓库根目录的 .env。")
