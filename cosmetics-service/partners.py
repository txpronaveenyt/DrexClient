"""Validation for the launcher partner directory."""

import ipaddress
import re

MAX_PARTNERS = 100
HOST_LABEL = re.compile(r"[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")
PORT = re.compile(r"[0-9]{1,5}")


def address(value):
    text = value.strip().lower()
    if not text or len(text) > 270:
        raise ValueError("Enter a Java server hostname, IPv4 or IPv6 address.")
    port = None
    if text.startswith("["):
        host, close, suffix = text[1:].partition("]")
        if not close or ":" not in host or (suffix and not suffix.startswith(":")):
            raise ValueError("Use [IPv6] or [IPv6]:port.")
        if suffix:
            port = suffix[1:]
    elif text.count(":") == 1:
        host, port = text.split(":", 1)
    else:
        host = text
    if ":" in host:
        if "%" in host:
            raise ValueError("IPv6 zone identifiers are unsupported.")
        try:
            host = f"[{ipaddress.IPv6Address(host).compressed}]"
        except ValueError:
            raise ValueError("Enter a valid IPv6 address.") from None
    else:
        try:
            host = host.encode("idna").decode("ascii")
        except UnicodeError:
            raise ValueError("Enter a valid server hostname.") from None
        if len(host) > 253 or not all(HOST_LABEL.fullmatch(label) for label in host.removesuffix(".").split(".")):
            raise ValueError("Enter a valid server hostname.")
    if port is None:
        return host
    if not PORT.fullmatch(port) or not 1 <= int(port) <= 65535:
        raise ValueError("Enter a port from 1 to 65535.")
    return f"{host}:{int(port)}"


def fields(form):
    name = form.get("name", "").strip()
    if not 1 <= len(name) <= 60 or any(ord(char) < 32 or ord(char) == 127 for char in name):
        raise ValueError("Enter a server name from 1 to 60 characters.")
    order = form.get("position", "0")
    if not PORT.fullmatch(order) or int(order) > 9999:
        raise ValueError("Display order must be from 0 to 9999.")
    return name, address(form.get("address", "")), int(order), int(form.get("published") == "1")
