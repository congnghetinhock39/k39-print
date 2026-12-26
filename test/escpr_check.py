"""Reads back what EscPrTest wrote, without using the Java code. Usage: escpr_check.py FOLDER [preview.png]"""
import struct, sys, zlib

W, H = 2892, 4125


def reference(src, n):
    """Line-by-line transcription of RunLengthEncode in Epson's epson-escpr-api.c (bpp = 3). None = not packed."""
    px = [src[i * 3:i * 3 + 3] for i in range(n)]
    out, count, size = bytearray(), 0, 0
    while count < n:
        if count + 1 < n and px[count] == px[count + 1]:
            rep = 2
            while count + rep < n and rep < 0x81 and px[count + rep - 1] == px[count + rep]:
                rep += 1
            size += 4
            if size > n * 3:
                return None
            out.append((0xFF - rep + 2) & 0xFF)
            out += px[count]
        else:
            rep = 1
            while count + rep + 1 < n and rep < 0x80 and px[count + rep] != px[count + rep + 1]:
                rep += 1
            size += 1 + rep * 3
            if size > n * 3:
                return None
            out.append(rep - 1)
            out += src[count * 3:(count + rep) * 3]
        count += rep
    return bytes(out)


def unpack(data):
    out, i = bytearray(), 0
    while i < len(data):
        c = data[i]
        i += 1
        if c < 128:
            out += data[i:i + (c + 1) * 3]
            i += (c + 1) * 3
        else:
            out += data[i:i + 3] * (257 - c)
            i += 3
    return bytes(out)


def lines(path):
    d, i, total, packed = open(path, "rb").read(), 0, 0, 0
    while i < len(d):
        n, length = struct.unpack(">Hi", d[i:i + 6])
        i += 6
        src = d[i:i + n * 3]
        i += n * 3
        want = reference(src, n)
        if length < 0:
            assert want is None, total
        else:
            got = d[i:i + length]
            i += length
            assert got == want and unpack(got) == src, total
            packed += 1
        total += 1
    print("lines:", total, "packed:", packed, "- same as Epson's algorithm")


def job(path, preview):
    d = open(path, "rb").read()
    at = [0]

    def expect(b):
        assert d[at[0]:at[0] + len(b)] == b, (at[0], b, d[at[0]:at[0] + 24])
        at[0] += len(b)

    def take(n):
        v = d[at[0]:at[0] + n]
        at[0] += n
        return v

    def remote():
        found = []
        expect(b"\x1b(R\x08\x00\x00REMOTE1")
        while d[at[0]] != 0x1B:
            name = take(2)
            found.append((name.decode(), take(struct.unpack("<H", take(2))[0])))
        expect(b"\x1b\x00\x00\x00")
        return found

    def command():
        expect(b"\x1b")
        group = take(1)
        length = struct.unpack("<I", take(4))[0]
        return group, take(4).decode(), take(length)

    expect(b"\x00\x00\x00\x1b\x01@EJL 1284.4\n@EJL     \n\x1b@")
    start = remote()
    assert [n for n, _ in start] == ["TI", "JS", "JH", "HD", "PP", "US", "US"], start
    assert dict(start)["TI"] == bytes([0, 0x07, 0xEA, 12, 23, 23, 59, 1])
    assert len(dict(start)["JH"]) == 14
    expect(b"\x1b(R\x06\x00\x00ESCPR")
    assert command() == (b"q", "setq", bytes([0, 1, 0, 0, 0, 0, 0, 0, 0]))
    assert command() == (b"q", "seti", bytes(10))
    group, name, p = command()
    assert (group, name) == (b"j", "setj") and struct.unpack(">IIHHIIBB", p) == (2976, 4209, 42, 42, W, H, 0, 0)
    pages = []
    while True:
        group, name, p = command()
        if name == "endj":
            break
        assert (group, name) == (b"p", "sttp") and p == b""
        group, name, p = command()
        assert (group, name) == (b"p", "setn")
        left, rows, last = p[0], {}, -1
        while True:
            group, name, p = command()
            if name == "endp":
                assert p == b"\x00"
                break
            assert (group, name) == (b"d", "dsnd")
            x, y, mode, n = struct.unpack(">HHBH", p[:7])
            data = p[7:]
            assert x == 0 and last < y < H and n == len(data)
            last = y
            rows[y] = unpack(data) if mode else data
            assert len(rows[y]) == W * 3, (y, len(rows[y]))
        pages.append((left, rows))
    expect(b"\x1b@")
    assert remote() == [("JE", b"\x00")]
    assert at[0] == len(d)

    def colour(x, y):
        if y < 100:
            return b"\xff\xff\xff"
        if y < 200:
            return b"\xff\x00\x00" if x < 964 else b"\x00\xff\x00" if x < 1928 else b"\x00\x00\xff"
        if y < 300:
            return ((x * 7919 + y * 104729) & 0xFFFFFF).to_bytes(3, "big")
        if y >= 4100:
            return b"\x00\x00\x00"
        return b"\x20\x20\x20" if (x // 100 + y // 100) % 2 == 0 else b"\xff\xff\xff"

    assert [left for left, _ in pages] == [2, 1]
    white = b"\xff" * (W * 3)
    for y in list(range(0, H, 97)) + [99, 100, 199, 200, 299, 300, 4099, 4100, H - 1]:
        want = b"".join(colour(x, y) for x in range(W))
        assert pages[0][1].get(y, white) == want, y
    assert pages[0][1] == pages[1][1]
    print("job:", len(d), "bytes, 2 sheets,", len(pages[0][1]), "lines on each - read back correctly")
    if preview:
        step = 6
        raw = b"".join(b"\x00" + b"".join(pages[0][1].get(y, white)[x * 3:x * 3 + 3] for x in range(0, W, step))
                       for y in range(0, H, step))

        def chunk(tag, body):
            return struct.pack(">I", len(body)) + tag + body + struct.pack(">I", zlib.crc32(tag + body))

        head = struct.pack(">IIBBBBB", len(range(0, W, step)), len(range(0, H, step)), 8, 2, 0, 0, 0)
        open(preview, "wb").write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", head) + chunk(b"IDAT", zlib.compress(raw))
                                  + chunk(b"IEND", b""))


if __name__ == "__main__":
    lines(sys.argv[1] + "/lines.bin")
    job(sys.argv[1] + "/job.prn", sys.argv[2] if len(sys.argv) > 2 else None)
