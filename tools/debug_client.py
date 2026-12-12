#!/usr/bin/env python3
"""Connect to the LAN console of a running IntegApp script debugger."""

import argparse
import getpass
import hashlib
import hmac
import ipaddress
import json
import socket
import ssl
import sys

RESPONSE_LIMIT = 128 * 1024
PRIVATE_NETWORKS = tuple(map(ipaddress.IPv4Network, ("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16")))


def send(address, port, fingerprint, token, command):
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_CLIENT)
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    context.check_hostname = False
    # Sessions use a locally generated certificate. Pin its fingerprint before sending the token.
    context.verify_mode = ssl.CERT_NONE
    with socket.create_connection((address, port), timeout=4) as connection:
        with context.wrap_socket(connection, server_hostname=address) as encrypted:
            actual = hashlib.sha256(encrypted.getpeercert(binary_form=True)).hexdigest()
            if not hmac.compare_digest(fingerprint, actual):
                raise ValueError("TLS fingerprint mismatch. Check the fingerprint on the device.")
            encrypted.sendall(f"{token}\n{command}\n".encode("ascii"))
            with encrypted.makefile("rb") as reply:
                line = reply.readline(RESPONSE_LIMIT + 1)
    return parse_reply(line)


def parse_reply(line):
    if not line or len(line) > RESPONSE_LIMIT or not line.endswith(b"\n"):
        raise ValueError("No valid response. Check the port and token on the device.")
    response = json.loads(line)
    if not isinstance(response, dict) or not isinstance(response.get("output"), str):
        raise ValueError("Invalid debugger response.")
    return response["output"]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("address", type=ipaddress.IPv4Address)
    parser.add_argument("port", type=int)
    parser.add_argument("fingerprint", help="SHA-256 TLS fingerprint shown on the device")
    args = parser.parse_args()
    fingerprint = args.fingerprint.lower().replace(":", "")
    if not any(args.address in network for network in PRIVATE_NETWORKS):
        parser.error("the address must be on a private IPv4 network")
    if not 1 <= args.port <= 65535:
        parser.error("invalid port")
    if len(fingerprint) != 64 or not all(c in "0123456789abcdef" for c in fingerprint):
        parser.error("the fingerprint must be 64 hexadecimal digits")
    token = getpass.getpass("Session token: ").strip()
    if len(token) != 32 or not all(c.isascii() and (c.isalnum() or c in "-_") for c in token):
        parser.error("invalid session token")

    print("Type help for commands or quit to disconnect.")
    while True:
        try:
            command = input("integapp> ").strip()
        except (EOFError, KeyboardInterrupt):
            return
        if command == "quit":
            return
        if not command:
            continue
        if len(command) > 512 or any(not 32 <= ord(c) <= 126 for c in command):
            print("Use up to 512 printable ASCII characters.", file=sys.stderr)
            continue
        try:
            print(send(str(args.address), args.port, fingerprint, token, command))
        except (OSError, ValueError) as error:
            print(error, file=sys.stderr)


if __name__ == "__main__":
    main()
