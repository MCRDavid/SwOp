#!/usr/bin/env python3
"""Compare two APKs entry by entry and report what differs.

Used by .github/workflows/reproducible.yml. Exits 0 when the files are
byte-identical, 1 otherwise. Signatures are not involved: both inputs are
unsigned release APKs.
"""
import hashlib
import sys
import zipfile


def entries(path):
    with zipfile.ZipFile(path) as z:
        out = {}
        for i in z.infolist():
            out[i.filename] = (
                hashlib.sha256(z.read(i)).hexdigest(),
                i.date_time,
                i.compress_type,
                i.external_attr,
            )
        order = [i.filename for i in z.infolist()]
    return out, order


def main(a, b):
    ha = hashlib.sha256(open(a, "rb").read()).hexdigest()
    hb = hashlib.sha256(open(b, "rb").read()).hexdigest()
    print(f"A {ha}  {a}")
    print(f"B {hb}  {b}")
    if ha == hb:
        print("Identical.")
        return 0
    ea, oa = entries(a)
    eb, ob = entries(b)
    for name in sorted(set(ea) | set(eb)):
        if name not in ea:
            print(f"only in B: {name}")
        elif name not in eb:
            print(f"only in A: {name}")
        elif ea[name][0] != eb[name][0]:
            print(f"content differs: {name}")
        elif ea[name] != eb[name]:
            print(f"metadata differs: {name} A={ea[name][1:]} B={eb[name][1:]}")
    if oa != ob:
        print("entry order differs")
    print("Not identical. If every entry matches, the difference is in zip layout (alignment, extra fields).")
    return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1], sys.argv[2]))
