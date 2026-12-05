# Generates the terminal (computer) block textures: an animated CRT screen, the casing and the keyboard.
import random, os, sys
from PIL import Image
out = sys.argv[1]
os.makedirs(out, exist_ok=True)
BG=(7,7,7,255); BONE=(216,200,168,255); DIMB=(120,110,92,255); RED=(255,31,61,255); CASE=(28,28,28,255); CASE2=(40,40,40,255); EDGE=(14,14,14,255)
random.seed(7)
lines=[random.randint(3,11) for _ in range(40)]
frames=8
img=Image.new('RGBA',(16,16*frames),BG)
for f in range(frames):
    oy=f*16
    for y in range(16):
        for x in range(16):
            img.putpixel((x,oy+y),(10,10,10,255) if y%2 else BG)
    # text lines scrolling up
    for row in range(6):
        ln=lines[(row+f)%len(lines)]
        y=2+row*2
        for x in range(2,2+ln):
            img.putpixel((x,oy+y),BONE if row<5 else DIMB)
    # the logo eye: nested squares top right, red core blinking
    for x in range(11,15):
        img.putpixel((x,oy+1),BONE); img.putpixel((x,oy+4),BONE)
    for y in range(1,5):
        img.putpixel((11,oy+y),BONE); img.putpixel((14,oy+y),BONE)
    if f%2==0:
        img.putpixel((12,oy+2),RED); img.putpixel((13,oy+2),RED); img.putpixel((12,oy+3),RED); img.putpixel((13,oy+3),RED)
    # cursor
    if f%4<2:
        img.putpixel((2+lines[(5+f)%len(lines)]%9,oy+14),RED)
img.save(f'{out}/computer_screen.png')
open(f'{out}/computer_screen.png.mcmeta','w').write('{"animation":{"frametime":5}}')
c=Image.new('RGBA',(16,16),CASE)
for x in range(16):
    for y in range(16):
        if x in (0,15) or y in (0,15): c.putpixel((x,y),EDGE)
        elif y%3==0 and 3<x<12 and y>9: c.putpixel((x,y),EDGE)   # vents
        elif (x+y)%7==0: c.putpixel((x,y),CASE2)
c.save(f'{out}/computer_case.png')
k=Image.new('RGBA',(16,16),EDGE)
for x in range(16):
    for y in range(16):
        if x%2==1 and y%2==1 and 0<x<15 and 0<y<15: k.putpixel((x,y),(60,60,60,255))
for x in range(5,11): k.putpixel((x,13),(80,80,80,255))
k.putpixel((14,1),RED)
k.save(f'{out}/computer_keys.png')
print('ok')
