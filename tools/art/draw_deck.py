"""Original layered shelf and cartridge artwork for self-built binaries (Apache-2.0)."""
import json
import sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
ROOT = Path(__file__).resolve().parents[2]
SHELVES = [[],[615],[433,760],[330,585,840]]
COLORS = ['#a94738','#41637d','#c2a35d','#60715b','#5c586d','#423d3c']
NAMED = dict(zip(['red','blue','gold','green','violet','black'],COLORS))
NAMED['cream']='#d4cbbc'

def material(name, w, h, mode, font):
    img=Image.new(mode,(w,h),(0,0,0,0) if mode=='RGBA' else '#d8cbbb')
    d=ImageDraw.Draw(img)
    if name.startswith('cab_rows_') or name in ('cabinet_all','deck_cavity','cartridge_panel'):
        for y in range(h):
            v=int(228-25*y/h)
            d.line((0,y,w,y),fill=(v,v-12,v-30))
        d.rounded_rectangle((25,93,w-26,h-110),30,fill='#b5a58e',outline='#84745d',width=5)
        d.rounded_rectangle((48,111,w-49,h-126),20,fill='#cbbca7')
        if name.startswith('cab_rows_') or name=='cabinet_all':
            levels=SHELVES[int(name[-1])] if name[-1].isdigit() else SHELVES[3]
            for y in levels:
                d.polygon([(45,y),(w-46,y),(w-60,y+21),(60,y+21)],fill='#8d7663')
                d.line((46,y,w-47,y),fill='#f2e1c7',width=6)
        elif name=='deck_cavity':
            d.rounded_rectangle((80,138,665,769),28,fill='#51473f',outline='#957c64',width=10)
    elif name.startswith('cab_shell_') or name.startswith('cartridge_') and name.split('_')[-1] in NAMED:
        color=COLORS[int(name[-1])] if name.startswith('cab_shell_') else NAMED[name.split('_')[-1]]
        x,y=max(2,w//28),max(2,h//35)
        d.rounded_rectangle((x,y,w-x-1,h-y-1),max(4,min(w,h)//14),fill=color,outline='#483c38',width=max(2,w//70))
        d.rounded_rectangle((w*.12,h*.13,w*.88,h*.76),max(3,w//36),fill='#efdfc4',outline='#836c56',width=max(1,w//100))
        for i in range(4):
            yy=int(h*(.81+.026*i))
            d.line((w*.16,yy,w*.84,yy),fill='#5e4740',width=max(1,h//100))
    elif name in ('cartridge_paper','deck_paper','classic_start_texture'):
        d.rectangle((0,0,w-1,h-1),fill='#ede0c9')
        for y in range(0,h,5):
            d.line((0,y,w,y),fill='#e8dac0')
    elif name=='cartridge_logo':
        d.text((w/2,h*.47),'YUEBAN CLASSICS',anchor='mm',font=ImageFont.truetype(font,int(h*.68)),fill='#714139')
    elif name in ('cartridge_shadow','deck_reflection','cab_focus_reflection'):
        if name=='cartridge_shadow':
            d.ellipse((w*.03,h*.83,w*.97,h*.98),fill=(40,27,21,100))
        elif name=='deck_reflection':
            d.polygon([(w*.08,h*.04),(w*.5,h*.04),(w*.14,h*.72)],fill=(255,250,235,42))
        else:
            d.rounded_rectangle((2,2,w-3,h-3),h//2,fill=(255,249,213,190))
    elif name in ('cartridge_button','cartridge_lip','cartridge_divider'):
        d.rounded_rectangle((1,1,w-2,h-2),max(2,min(w,h)//6),fill='#ac8b70',outline='#635443',width=max(2,min(w,h)//16))
        d.line((w*.1,h*.19,w*.90,h*.19),fill='#e2c5a1',width=max(1,min(w,h)//18))
    else:
        raise ValueError(name)
    return img

if __name__=='__main__':
    slots=json.loads((ROOT/'tools/art/slots.json').read_text())['products']
    for path,(w,h,mode) in slots.items():
        dest=ROOT/path
        if dest.stem in ('classic-crt','coast_dawn','wechat','flippet_fawn_atlas','flippet_motion_atlas'):continue
        img=material(dest.stem,w,h,mode,sys.argv[1])
        if dest.suffix=='.webp': img.save(dest,lossless=True)
        else: img.save(dest)
