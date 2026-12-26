"""Run against a newly launched Companion, without a connected controller."""
import socket
import struct

with socket.create_connection(("127.0.0.1", 61178), timeout=3) as client:
    stream = client.makefile("rb")

    def state():
        length, = struct.unpack(">I", stream.read(4))
        assert 0 < length < 64
        data = list(map(int, stream.read(length).split(b",")))
        assert len(data) == 13
        return data

    client.sendall(b"@1\n")
    initial = state()
    assert initial[12] == 1
    for note, field in [(87, 11), (91, 12)]:
        for expected in [1 - initial[field], initial[field]]:
            client.sendall(f"@3,{note}\n".encode())
            for _ in range(8):
                if state()[field] == expected:
                    break
            else:
                raise AssertionError(f"Button {note} did not toggle")
    original = initial[4]
    change = -1 if original else 1
    client.sendall(f"@2,4,{change}\n".encode())
    for _ in range(8):
        if state()[4] != original:
            break
    else:
        raise AssertionError("Volume ring did not respond")
    client.sendall(f"@2,4,{-change}\n".encode())
    print("Loopback OK")
