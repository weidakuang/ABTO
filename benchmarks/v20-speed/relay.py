"""Use a localhost relay to repeat the timing test with a normal signed-in client."""
import argparse
import socket
import threading
import time

from pacer import relay


def serve(local, remote, mbps):
    if local == remote:
        raise ValueError("Choose a different port from the game server.")
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", local))
        listener.listen()
        print(f"Direct connect to 127.0.0.1:{listener.getsockname()[1]}", flush=True)
        print("session,start_ms,sample_ms,down,up", flush=True)
        session = 0
        while True:
            client, _ = listener.accept()
            with client, socket.create_connection(("127.0.0.1", remote)) as server:
                for stream in (server, client):
                    stream.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
                session += 1
                count = [0, 0]
                start = time.time_ns() // 1_000_000
                directions = ((server, client), (client, server))
                pipes = [threading.Thread(target=relay, args=(a, b, count, d, mbps * 1_000_000),
                                          daemon=True) for d, (a, b) in enumerate(directions)]
                for pipe in pipes:
                    pipe.start()
                while all(pipe.is_alive() for pipe in pipes):
                    print(session, start, time.time_ns() // 1_000_000, *count, sep=",", flush=True)
                    time.sleep(.015)
                for stream in (client, server):
                    try:
                        stream.shutdown(socket.SHUT_RDWR)
                    except OSError:
                        pass
                for pipe in pipes:
                    pipe.join(timeout=1)
                print(session, start, time.time_ns() // 1_000_000, *count, sep=",", flush=True)


if __name__ == "__main__":
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument("--listen", type=int, default=25566)
    args.add_argument("--server", type=int, default=25565)
    args.add_argument("--mbps", type=int, choices=(0, 2, 5), default=0)
    opts = args.parse_args()
    try:
        serve(opts.listen, opts.server, opts.mbps)
    except KeyboardInterrupt:
        pass
