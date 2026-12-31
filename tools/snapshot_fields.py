"""Independent test decoder; no production digest or implementation imports."""
import gzip,io,struct

def integer(f):return struct.unpack('>i',f.read(4))[0]
def blob(f):return f.read(integer(f))
def fields(file):
    return fields_bytes(file.read_bytes())
def fields_bytes(data):
    f=io.BytesIO(gzip.decompress(data));assert integer(f)==0x41425431
    parts={}
    for _ in range(integer(f)):
        key=integer(f);parts[key]=blob(f)
    assert not f.read()
    meta=io.BytesIO(parts[0]);position=tuple(integer(meta) for _ in range(4));heights={}
    for _ in range(integer(meta)):
        kind=integer(meta);heights[kind]=tuple(struct.unpack('>q',meta.read(8))[0] for _ in range(integer(meta)))
    entities=[]
    for _ in range(integer(meta)):
        context=tuple(integer(meta) for _ in range(3));entities.append((context,blob(meta)))
    assert not meta.read()
    sections=[]
    for i in range(position[3]):
        section=io.BytesIO(parts[i+1]);blocks=struct.unpack('>4096i',section.read(4096*4));biomes=tuple(blob(section).decode() for _ in range(64));assert not section.read()
        sections.append((blocks,biomes))
    assert len(parts)==len(sections)+2
    return position,heights,entities,sections,parts[255]
