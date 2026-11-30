"""生成本机数据库和登录凭据，保留已有配置。"""
import os
import secrets
import tempfile
from pathlib import Path

PASSWORD_KEYS = ("DB_PASSWORD", "MYSQL_ROOT_PASSWORD", "BT_WAREHOUSE_PASSWORD",
                 "BT_QC_PASSWORD", "BT_EAST_PASSWORD", "BT_WEST_PASSWORD")


def ensure_config(path, template):
    existed = path.is_file()
    original = path.read_text(encoding="utf-8") if existed else template
    lines = original.splitlines()
    for key in PASSWORD_KEYS:
        positions = [i for i, line in enumerate(lines) if line.startswith(key + "=")]
        if positions and lines[positions[-1]].split("=", 1)[1].strip() not in ("", "''", '""'):
            continue
        assignment = key + "=" + secrets.token_hex(20)
        if positions:
            lines[positions[-1]] = assignment
        else:
            lines.append(assignment)
    updated = "\n".join(lines) + "\n"
    if existed and original == updated:
        os.chmod(path, 0o600)
        return
    # 临时文件先写完再替换，中断时不会留下半份配置。
    fd, temp = tempfile.mkstemp(dir=path.parent, prefix=".env-")
    try:
        with os.fdopen(fd, "w", encoding="utf-8", newline="\n") as handle:
            handle.write(updated)
        os.replace(temp, path)
    finally:
        Path(temp).unlink(missing_ok=True)
