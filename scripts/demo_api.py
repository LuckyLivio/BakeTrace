"""单机演示与验收脚本共用的登录会话。"""
import json
import os
from http.cookiejar import CookieJar
from urllib.error import HTTPError
from urllib.request import HTTPCookieProcessor, Request, build_opener


class Client:
    def __init__(self, username):
        self.base = os.getenv("API_BASE", "http://127.0.0.1:8080/api")
        self.http = build_opener(HTTPCookieProcessor(CookieJar()))
        self.call("/auth/login", {"username": username, "password": os.environ["BT_" + username.upper() + "_PASSWORD"]})

    def send(self, path, payload=None):
        body = None if payload is None else json.dumps(payload).encode()
        req = Request(self.base + path, data=body, headers={"Content-Type": "application/json"})
        try:
            reply = self.http.open(req, timeout=30)
        except HTTPError as error:
            reply = error
        with reply:
            return reply.status, json.load(reply)

    def call(self, path, payload=None):
        status, result = self.send(path, payload)
        if status not in (200, 201):
            raise RuntimeError(f"{path} 返回 {status} {result}")
        return result
