"""Run against a newly launched Companion, without a connected controller."""
import socket
import struct

with socket.create_connection(("127.0.0.1", 61178), timeout=3) as client:
    stream = client.makefile("rb")

    def state():
        length, = struct.unpack(">I", stream.read(4))
        assert 0 < length < 64
        data = list(map(int, stream.read(length).split(b",")))
        assert len(data) == 11
        return data

    client.sendall(b"@1\n")
    original = state()[4]
    change = -1 if original else 1
    client.sendall(f"@2,4,{change}\n".encode())
    for _ in range(8):
        if state()[4] != original:
            break
    else:
        raise AssertionError("Volume ring did not respond")
    client.sendall(f"@2,4,{-change}\n".encode())
    print("Loopback OK")
