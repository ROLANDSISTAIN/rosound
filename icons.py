from PIL import Image, ImageDraw
S=96
def mk(n,draw,color=(255,200,87,255)):
    im=Image.new('RGBA',(S,S),(0,0,0,0)); draw(ImageDraw.Draw(im),color); im.save(f'res/drawable-xxhdpi/{n}.png')
mk('ic_play',lambda d,c:d.polygon([(28,18),(28,78),(78,48)],fill=c))
mk('ic_pause',lambda d,c:[d.rectangle([26,20,40,76],fill=c),d.rectangle([56,20,70,76],fill=c)])
mk('ic_next',lambda d,c:[d.polygon([(20,24),(20,72),(58,48)],fill=c),d.rectangle([62,24,72,72],fill=c)])
mk('ic_prev',lambda d,c:[d.polygon([(76,24),(76,72),(38,48)],fill=c),d.rectangle([24,24,34,72],fill=c)])
mk('ic_note',lambda d,c:[d.ellipse([24,58,48,76],fill=c),d.rectangle([42,22,48,68],fill=c),d.polygon([(42,22),(72,16),(72,34),(48,38)],fill=c)],(255,255,255,255))
# launcher icon: gold sound bars on plum
im=Image.new('RGBA',(576,576),(0,0,0,0)); d=ImageDraw.Draw(im)
d.rounded_rectangle([0,0,575,575],radius=140,fill=(76,29,99,255))
for i,h in enumerate([150,280,380,230,320]):
    x=102+i*82; d.rounded_rectangle([x,288-h//2,x+44,288+h//2],radius=22,fill=(255,200,87,255))
im.resize((144,144),Image.LANCZOS).save('res/drawable-xxhdpi/icon.png')

# shuffle / repeat symbols, drawn large then reduced for smooth edges
from PIL import ImageFont
def sym(name, kind):
    im=Image.new('RGBA',(384,384),(0,0,0,0)); d=ImageDraw.Draw(im); W=(255,255,255,255); w=28
    def head(x,y,dx): d.polygon([(x+52*dx,y),(x,y-46),(x,y+46)],fill=W)
    if kind=='shuffle':
        for a,b in ((112,272),(272,112)):
            d.line([(48,a),(112,a),(240,b),(290,b)],fill=W,width=w,joint='curve'); head(286,b,1)
    else:
        d.line([(64,200),(64,128),(96,104),(278,104)],fill=W,width=w,joint='curve'); head(274,104,1)
        d.line([(320,184),(320,256),(288,280),(106,280)],fill=W,width=w,joint='curve'); head(110,280,-1)
        if kind=='one':
            d.line([(172,170),(200,150),(200,238)],fill=W,width=24,joint='curve')
    im.resize((96,96),Image.LANCZOS).save(f'res/drawable-xxhdpi/{name}.png')
sym('ic_shuffle','shuffle'); sym('ic_repeat','repeat'); sym('ic_repeat_one','one')

def order():
    im=Image.new('RGBA',(384,384),(0,0,0,0)); d=ImageDraw.Draw(im); W=(255,255,255,255)
    for y in (128,264):
        d.line([(48,y),(290,y)],fill=W,width=28); d.polygon([(338,y),(286,y-46),(286,y+46)],fill=W)
    im.resize((96,96),Image.LANCZOS).save('res/drawable-xxhdpi/ic_order.png')
order()
