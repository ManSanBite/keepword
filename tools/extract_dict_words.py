#!/usr/bin/env python3
"""Prints "frequency<TAB>word" for every word in a HeliBoard v2 binary dictionary (.dict), most common first.
Usage: extract_dict_words.py keyboard/app/src/main/assets/dicts/main_en-US.dict > words.tsv"""
import sys, struct
d=open(sys.argv[1],'rb').read()
hs=struct.unpack('>I',d[8:12])[0]
out={}
def rdchar(p):
    b=d[p]
    if b==0x1f: return None,p+1
    if b<0x20:
        return (b<<16)|(d[p+1]<<8)|d[p+2], p+3
    return b,p+1
def addr(p,size,signed):
    v=int.from_bytes(d[p:p+size],'big')
    if signed:
        sb=1<<(8*size-1)
        if v & sb: v=-(v & (sb-1))
    return v
SIGNED=False
stack=[(hs,'')]
count=0
while stack:
    p,prefix=stack.pop()
    n=d[p]; p+=1
    if n&0x80: n=((n&0x7f)<<8)|d[p]; p+=1
    for _ in range(n):
        flags=d[p]; p+=1
        chars=[]
        if flags&0x20:
            while True:
                c,p=rdchar(p)
                if c is None: break
                chars.append(c)
        else:
            c,p=rdchar(p); chars.append(c)
        w=prefix+''.join(map(chr,chars))
        if flags&0x10:
            out[w]=d[p]; p+=1
        asz=(flags&0xC0)>>6
        if asz:
            a=addr(p,asz,SIGNED)
            stack.append((p+a,w)); p+=asz
        if flags&0x08:  # shortcuts: 2-byte size incl itself
            sz=struct.unpack('>H',d[p:p+2])[0]; p+=sz
        if flags&0x04:  # bigrams
            while True:
                bf=d[p]; p+=1
                p+=(bf&0x30)>>4
                if not bf&0x80: break
for w,f in sorted(out.items(), key=lambda x:-x[1]):
    print(f"{f}\t{w}")
