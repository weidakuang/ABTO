"""Test the pacing function on a socket pair. Counts raw application bytes."""
import socket
import threading
import time

from pacer import relay


def measure(mbps, size=1_500_000):
    source, ingress = socket.socketpair()
    egress, target = socket.socketpair()
    count = [0]

    def send():
        source.sendall(bytes(size))
        source.shutdown(socket.SHUT_WR)

    with source, ingress, egress, target:
        forwarder = threading.Thread(target=relay, args=(ingress, egress, count, 0, mbps * 1_000_000))
        sender = threading.Thread(target=send)
        forwarder.start()
        start = time.monotonic()
        sender.start()
        received = 0
        while block := target.recv(65536):
            received += len(block)
        elapsed = time.monotonic() - start
        sender.join()
        forwarder.join()
        if received != size or count != [size]:
            raise RuntimeError("Relay did not transfer the expected bytes.")
        print(mbps, size, round(elapsed, 3), round(8 * size / elapsed / 1e6, 3))


if __name__ == "__main__":
    for rate in (2, 5):
        measure(rate)
