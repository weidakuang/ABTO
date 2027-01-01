import time

def relay(source, target, counters, direction, bits_per_second):
    deadline = 0.0
    step = 1460 if bits_per_second else 65536
    try:
        while data := source.recv(step):
            if bits_per_second:
                now = time.monotonic()
                deadline = max(now - 0.002, deadline) + len(data) * 8 / bits_per_second
                if deadline > now:
                    time.sleep(deadline - now)
            target.sendall(data)
            counters[direction] += len(data)
    except OSError:
        pass
    try:
        target.shutdown(1)
    except OSError:
        pass
