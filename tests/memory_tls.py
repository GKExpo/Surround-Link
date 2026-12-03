"""Exercise OpenSSL's real TLS engine without a network adapter."""
import queue
import ssl
from contextlib import nullcontext

class Peer:
    def __init__(self, context, server, incoming, outgoing):
        self.incoming, self.outgoing = incoming, outgoing
        self.read_bio, self.write_bio = ssl.MemoryBIO(), ssl.MemoryBIO()
        self.session = context.wrap_bio(self.read_bio, self.write_bio, server_side=server)

    def call(self, operation, *args):
        while True:
            try:
                return operation(*args)
            except ssl.SSLWantReadError:
                self.flush()
                data = self.incoming.get(timeout=5)
                if data is None:
                    self.read_bio.write_eof()
                else:
                    self.read_bio.write(data)
            finally:
                self.flush()

    def flush(self):
        if self.write_bio.pending:
            self.outgoing.put(self.write_bio.read())

    def handshake(self):
        self.call(self.session.do_handshake)

    def sendall(self, data):
        while data:
            count = self.call(self.session.write, data)
            data = data[count:]

    def read(self, count):
        return self.call(self.session.read, count)

    def makefile(self, mode):
        return nullcontext(self)

    def end(self):
        self.outgoing.put(None)


def pair(server_context, client_context):
    inbound, outbound = queue.Queue(), queue.Queue()
    return Peer(server_context, True, inbound, outbound), Peer(client_context, False, outbound, inbound)
