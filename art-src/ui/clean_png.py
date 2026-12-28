"""Discard render-job metadata without decoding, repainting or recompressing pixels."""
from pathlib import Path
import struct,zlib

def clean(path):
    path=Path(path);source=path.read_bytes();head=b'\x89PNG\r\n\x1a\n'
    if not source.startswith(head):raise ValueError(path)
    chunks=[head];pos=8
    allowed={b'IHDR',b'PLTE',b'IDAT',b'IEND',b'tRNS',b'gAMA',b'cHRM',b'sRGB'}
    while pos<len(source):
        size,=struct.unpack('>I',source[pos:pos+4]);kind=source[pos+4:pos+8];end=pos+12+size
        if end>len(source) or zlib.crc32(source[pos+4:end-4])!=struct.unpack('>I',source[end-4:end])[0]:raise ValueError('bad PNG '+str(path))
        if kind in allowed:chunks.append(source[pos:end])
        pos=end
    data=b''.join(chunks)
    if data!=source:path.write_bytes(data)
