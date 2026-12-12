import struct
import sys
import tarfile

with tarfile.open(sys.argv[1], 'r|xz') as runtime:
    found_java = found_vm = False
    rejected = []
    for member in runtime:
        if not member.isfile():
            continue
        data = runtime.extractfile(member).read()
        if member.name.removeprefix('./') == 'release':
            print(data.decode())
        if data[:4] != b'\x7fELF':
            continue
        if data[4:6] != b'\x02\x01' or struct.unpack_from('<H', data, 18)[0] != 183:
            rejected.append(member.name)
            continue
        offset = struct.unpack_from('<Q', data, 32)[0]
        size, count = struct.unpack_from('<HH', data, 54)
        loads = []
        for i in range(count):
            kind, _, pos, addr, _, _, _, alignment = struct.unpack_from('<IIQQQQQQ', data, offset+i*size)
            if kind == 1:
                loads.append(alignment >= 16384 and (addr-pos) % 16384 == 0)
        print(member.name, 'OK' if loads and all(loads) else 'FAIL')
        if not loads or not all(loads):
            rejected.append(member.name)
        found_java |= member.name.endswith('/bin/java')
        found_vm |= member.name.endswith('/libjvm.so')
    if rejected or not (found_java and found_vm):
        sys.exit(f'Unsupported runtime: {rejected}; java={found_java}, vm={found_vm}')