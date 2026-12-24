"""Original lathed and joinery props for the snow globe. Units in millimetres."""
from math import tau, sin, cos, sqrt
from pathlib import Path
import struct
import json
import hashlib

OUT = Path(__file__).resolve().parents[1]/'app/src/main/assets/models'
palette = {
    'walnut': (.23,.067,.024, .08,.42),
    'grain': (.39,.13,.04,.04,.48),
    'ebony': (.055,.016,.011,.08,.5),
    'brass': (.85,.45,.095,.78,.26),
    'gilt': (1,.72,.26,.65,.21),
    'enamel': (.018,.115,.11,.26,.34),
    'ribbon': (.57,.024,.022,.13,.38),
    'snow': (.86,.95,1,.03,.8),
    'ice': (.18,.65,.9,.15,.2),
    'amber': (1,.36,.035,.06,.32),
    'wick': (1,.79,.26,.02,.55),
}
geometry = {}
def face(m,a,b,c):
    x,y,z = [u-v for u,v in zip(b,a)]
    i,j,k = [u-v for u,v in zip(c,a)]
    n = [y*k-z*j,z*i-x*k,x*j-y*i]
    length = sqrt(sum(t*t for t in n))
    if length < 1e-7: return
    for pt in (a,b,c):
        geometry.setdefault(m,[]).append(([t*.001 for t in pt],[t/length for t in n]))

def quad(m,a,b,c,d):
    face(m,a,b,c)
    face(m,a,c,d)

def turn(m, profile, x=0,z=0,n=36):
    for i in range(n):
        def ring(r,h,j):
            return (x+r*cos(tau*j/n), h, z+r*sin(tau*j/n))
        for a,b in zip(profile,profile[1:]):
            quad(m,ring(*a,i),ring(*b,i),ring(*b,i+1),ring(*a,i+1))

def box(m,x,y,z,w,h,d,a=0):
    v = []
    for i in range(8):
        u,b,c = [(1 if i&(1<<k) else -1)*r*.5 for k,r in enumerate([w,h,d])]
        v.append((x+u*cos(a)-b*sin(a),y+u*sin(a)+b*cos(a),z+c))
    for f in [(4,5,7,6),(1,0,2,3),(0,4,6,2),(5,1,3,7),(2,6,7,3),(0,1,5,4)]:
        quad(m,*(v[j] for j in f))

def save(name):
    buf=bytearray()
    views,access,prims,mats=[],[],[],[]
    for m,verts in geometry.items():
        r,g,b,metal,rough=palette[m]
        mat=dict(name=m,pbrMetallicRoughness=dict(baseColorFactor=[r,g,b,1],metallicFactor=metal,roughnessFactor=rough))
        if m in ('amber','wick','ice'):
            mat['emissiveFactor']=[v*(.48 if m=='ice' else .94) for v in [r,g,b]]
        attrs={}
        for typ,arr in zip(['POSITION','NORMAL'],zip(*verts)):
            attrs[typ]=len(access)
            views.append(dict(buffer=0,byteOffset=len(buf),byteLength=len(arr)*12,target=34962))
            access.append(dict(bufferView=len(access),componentType=5126,type='VEC3',count=len(arr),
                               min=list(map(min,zip(*arr))),max=list(map(max,zip(*arr)))))
            for xyz in arr: buf.extend(struct.pack('<fff',*xyz))
        prims.append(dict(attributes=attrs,material=len(mats)))
        mats.append(mat)
    doc=dict(asset={'version':'2.0'},scene=0,scenes=[dict(nodes=[0])],nodes=[dict(mesh=0,name=name)],
             meshes=[dict(primitives=prims)],materials=mats,bufferViews=views,accessors=access,buffers=[dict(byteLength=len(buf))])
    meta=json.dumps(doc,separators=(',',':')).encode()
    meta+=b' '*(-len(meta)%4)
    data=struct.pack('<4sIII4s',b'glTF',2,28+len(meta)+len(buf),len(meta),b'JSON')+meta+struct.pack('<I4s',len(buf),b'BIN\0')+buf
    (OUT/(name+'.glb')).write_bytes(data)
    print(name, len(buf)//72,hashlib.sha256(data).hexdigest())
    geometry.clear()

# Turned walnut plinth with contrasting veneers, brass reed and enamel inlay.
turn('ebony',[(0,0),(183,0),(197,5),(197,10),(190,13),(0,13)],n=80)
turn('walnut',[(0,11),(189,11),(191,17),(178,23),(178,49),(194,55),(196,63),(184,68),(0,68)],n=80)
for h,r,w,m in [(12,193,3,'brass'),(22,181,2,'gilt'),(26,179,19,'enamel'),(46,181,2,'brass'),(57,197,3,'gilt'),(65,194,2,'grain')]:
    turn(m,[(r-4,h-1),(r,h),(r,h+w),(r-4,h+w+1)],n=80)
for i in range(80):
    a=tau*i/80
    turn('gilt',[(0,30),(3,35),(0,40)],179*cos(a),179*sin(a),5)
save('AtelierBase')
turn('brass',[(0,-44),(52,-44),(57,-40),(56,-34),(47,-27),(38,-9),(34,20),(27,34),(13,42),(0,43)])
turn('ebony',[(0,-46),(50,-46),(50,-44),(0,-44)])
turn('gilt',[(0,-61),(10,-58),(13,-51),(11,-40),(6,-38),(6,54),(0,56)])
for y,r in [(-39,58),(-26,48),(-13,42),(22,35)]:
    turn('gilt',[(r-6,y-2),(r,y),(r,y+2),(r-6,y+4)])
for i in [-1,1]:
    box('ribbon',i*20,48,3,38,19,15,i*.48)
    box('ribbon',i*17,31,21,12,40,6,i*.45)
box('gilt',0,49,6,14,15,20)
save('SolsticeBell')

def sash(m):
    box('walnut',0,0,0,122,135,18)
    for i in [-1,1]:
        for j in [-1,1]:
            box(m,i*27,j*29,11,45,50,8)
        box('brass',i*58,0,9,6,136,15)
        box('grain',i*33,79,0,82,13,26,-i*.49)
        box('snow',i*33,87,0,85,9,28,-i*.49)
    box('snow',0,-67,10,143,10,34)
    box('brass',0,0,17,5,114,6)
    box('brass',0,0,17,108,5,6)
sash('ice')
save('FrostPane')
sash('wick')
save('LitPane')
for i in (-1,1):
    box('walnut',0,-44,0,104,16,14,i*.19)
    turn('amber',[(0,-42),(25,-28),(20,-4),(6,17),(0,35)],i*16,0,10)
turn('wick',[(0,-42),(19,-27),(16,4),(9,20),(0,61)],0,17,12)
for s in (-1,1):
    turn('amber',[(0,-31),(11,-25),(9,-8),(0,16)],s*23,15,12)
    turn('wick',[(0,-30),(6,-21),(0,3)],s*23,22,10)
save('Ember')
# Cast-iron hearth, brick posts and a lintel.
box('ebony',0,0,-24,160,140,40)
for i in (-1,1):
    for n in range(6):
        box('walnut' if n%2 else 'grain',i*68,-51+n*22,0,30,20,85)
box('brass',0,61,0,180,14,90)
box('ebony',0,-65,0,180,10,105)
for i in range(-2,3):
    box('brass',i*19,-48,41,5,30,6)
for s in (-1,1):
    box('ebony',s*49,0,37,6,112,9)
    box('gilt',s*68,48,46,36,4,8)
    box('gilt',s*68,-56,46,36,4,8)
    box('gilt',s*68,5,46,15,15,6,.785)
box('grain',0,74,0,191,14,98)
box('brass',0,80,0,196,4,103)
box('walnut',0,89,0,201,13,109)
save('Stove')
# Open mechanical box with a pinned barrel, graduated comb and inlaid raised lid.
for w,h,d,y,m in [(252,10,174,6,'ebony'),(246,6,170,14,'brass'),(238,76,162,55,'walnut'),(246,5,170,94,'gilt'),(224,5,146,97,'ebony')]:
    box(m,0,y,0,w,h,d)
for i in (-1,1):
    box('brass',i*111,56,82,10,73,6)
    box('grain',i*96,114,-3,9,33,131)
box('enamel',0,56,82,186,50,4)
for j in range(2):
    box('gilt',0,56,86,25,25,5,.785)
    box('enamel',0,56,89,15,15,5,.785)
    box('brass',0,30+j*51,85,185,3,6)
box('walnut',0,152,-80,242,131,14)
box('brass',0,157,-71,222,103,5)
box('enamel',0,157,-67,212,95,5)
for i in range(6):
    box('gilt',0,157,-62,76 if i%2==0 else 50,4,4,i*tau/12)
for i in range(-8,9):
    box('gilt',10*i,111,42,7,8,53-i*2)
for i in range(-13,14):
    box('brass',i*6.8,119,-14,7,39,40)
    box('gilt',i*6.8,140,-14+11*sin(i*4),3,6,4)
save('WinterBox')
turn('brass',[(0,-30),(11,-30),(11,0),(0,4)])
box('gilt',44,0,0,104,10,13)
turn('grain',[(0,-6),(12,-4),(18,13),(13,34),(0,37)],89,0)
save('Winder')
# Round side table used only when no reliable surface exists.
turn('walnut',[(0,-1195),(283,-1195),(292,-1175),(116,-1130),(57,-1070),(46,-240),(91,-165),(114,-72),(0,-72)],n=48)
turn('ebony',[(0,-95),(494,-95),(513,-52),(598,-42),(612,-18),(606,-6),(0,-6)],n=96)
turn('brass',[(598,-24),(613,-23),(613,-20),(607,-16)],n=96)
turn('walnut',[(607,-9),(609,-5),(603,0),(0,0)],n=96)
for r in (523,528,577):
    turn('grain' if r==523 else 'brass',[(r,.3),(r-2,.3)],n=96)
turn('enamel',[(0,.2),(488,.2),(484,1),(0,1)],n=96)
save('MarquetryTable')
# A pair of timber gatehouses frames the snowy lane. Windows light independently.
box('ebony',0,20,0,396,40,312)
for i in range(10):
    box('grain' if i%3==0 else 'walnut',0,51+i*24,0,378,23,289)
for i in range(8):
    box('walnut',0,291+i*21,0,350-i*42,21,285)
for s in (-1,1):
    box('ebony',178*s,152,0,23,253,314)
    box('ebony',108*s,361,0,320,35,375,-s*.742)
    box('snow',108*s,388,0,322,32,387,-s*.742)
    box('snow',s*114,25,156,173,25,50)
    box('enamel',s*105,159,152,117,127,16)
    box('snow',s*105,224,160,127,14,33)
box('ebony',0,100,152,76,151,21)
box('brass',22,95,166,9,9,12)
box('snow',0,24,189,107,14,66)
box('grain',114,422,-61,58,157,65)
box('snow',114,506,-61,79,18,84)
save('Gatehouse')
