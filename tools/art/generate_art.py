"""Rebuild the CRT and pet atlases. The bundled wallpaper is a separate project asset."""
from pathlib import Path
from math import sin, cos, pi
import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / "app/src/main"
DRAWABLE = MAIN / "res/drawable-nodpi"
AA = Image.Resampling.LANCZOS


def coast():
    w, h = 1536, 1024
    y, x = np.mgrid[0:h, 0:w] / np.array([h, w])[:, None, None]
    rng = np.random.default_rng(6183)
    horizon = .548
    colors = [(0, (42, 64, 99)), (.28, (119, 146, 169)), (.44, (224, 184, 168)),
              (horizon, (248, 201, 153)), (.55, (139, 164, 173)), (.79, (67, 116, 138)),
              (1, (26, 66, 95))]
    image = np.stack([np.interp(y, [a for a,b in colors], [b[c] for a,b in colors])
                      for c in range(3)], axis=-1)
    def paint(rgb, opacity):
        nonlocal image
        opacity = np.clip(opacity, 0, 1)[:, :, None]
        image = image * (1-opacity) + np.array(rgb) * opacity

    def noise(cols, rows):
        src = Image.fromarray(rng.normal(size=(rows, cols)).astype("float32"))
        return np.asarray(src.resize((w, h), Image.Resampling.BICUBIC))

    clouds = .6*noise(8, 25) + .29*noise(22, 59) + .11*noise(46, 145)
    height = np.exp(-((y-.31)/.17)**2)
    paint((255, 210, 185), np.maximum(clouds-.12, 0)*height*.33)
    paint((108, 128, 161), np.maximum(-clouds-.3, 0)*height*.17)
    radius = ((x-.68)*1.5)**2 + (y-.466)**2
    paint((255, 218, 162), .65*np.exp(-radius/.012)*(y<horizon))
    paint((255, 233, 177), np.clip((.028-np.sqrt(radius))*h,0,1))
    # Low islands lose contrast in the morning haze.
    for i, color in enumerate([(185,164,160),(161,153,160),(138,146,155)]):
        ridge = horizon - .034*np.exp(-((x-.08-i*.07)/.26)**2) * (
            1.12+.34*np.sin(x*24+i*1.9)+.16*np.sin(x*57+i))
        paint(color, ((y>ridge)&(y<horizon))* (.57+i*.11))
    depth=np.maximum(0,(y-horizon)/(1-horizon))
    swell = np.sin(390*np.log1p(depth*2.9) + 3.3*noise(12,22) + 2*np.sin(x*17))
    ripples = np.clip(swell*.72 + noise(120,310)*.35, -.6, .9)
    paint((211,215,203), np.maximum(ripples,0)*(.06+depth*.13)*(y>horizon))
    paint((36, 86, 112), np.maximum(-ripples,0)*.16*(y>horizon))
    reflection = np.exp(-((x-.68)/(.018+.1*depth))**2)*np.exp(-depth*4.5)
    paint((249,207,155), reflection*(.16+.62*np.maximum(ripples,0))*(y>horizon))
    for i,(base, width, tone) in enumerate([
        (.56,.53,(111,143,151)),(.612,.47,(81,119,132)),(.683,.385,(51,92,108)),
        (.788,.30,(38,74,88)),(.91,.225,(30,57,72))]):
        edge=base + x*(.13+i*.008) + .010*np.sin(x*(23+i*4)+i)
        end=width + .020*np.sin(y*34+i)
        distance=end-x
        shore=edge + .095*np.maximum(distance,0) + .006*np.sin(x*53 + i*.8)
        land=(y>=edge)&(y<=shore)&(distance>0)
        paint(tone,land)
        paint((225,222,198), ((y>shore)&(y<shore+.0016+i*.00022)&(distance>0))*.69)
    grain=rng.normal(0,.65,size=(h,w,1))
    Image.fromarray(np.clip(image+grain,0,255).astype('uint8')).save(DRAWABLE/'coast_dawn.png')


class Painter:
    """Antialiased drawing surface using fixed logical coordinates."""
    def __init__(self, size, scale=3, background=(0,0,0,0)):
        self.s=scale
        self.image=Image.new('RGBA',(size[0]*scale,size[1]*scale),background)
        self.draw=ImageDraw.Draw(self.image)
    def coords(self, coords):
        return tuple(round(v*self.s) for v in coords)
    def box(self, coords, color):
        self.draw.rectangle(self.coords(coords),fill=color)
    def oval(self, coords, color):
        self.draw.ellipse(self.coords(coords),fill=color)
    def poly(self, coords, color):
        self.draw.polygon([self.coords(p) for p in coords],fill=color)
    def line(self, pts, color, width):
        self.draw.line([self.coords(p) for p in pts], fill=color,
                       width=max(1, round(width*self.s)),joint="curve")
    def finish(self,size):
        return self.image.resize(size,AA)


def crt():
    p=Painter((612,363),2,(31,42,52,255))
    for yy in range(0,265):
        t=yy/265
        p.box((0,yy,612,yy+1),(round(29+14*t),round(39+20*t),round(49+14*t)))
    # Amber light entering a quiet study, above an oiled wooden console.
    for k in range(3):
        p.poly([(0,24+48*k),(133,19+40*k),(132,30+40*k),(0,39+48*k)],(58,69,70))
    p.poly([(0,277),(612,237),(612,363),(0,363)],(97,75,63))
    p.poly([(0,297),(612,254),(612,363),(0,363)],(68,57,55))
    for i in range(16):
        p.line([(0,308+i*5),(228,291+i*5),(612,263+i*5)],(83,67,60),.7)
    p.oval((141,245,550,280),(43,44,45))
    # Original cabinet with its four screen corners anchored by ClassicCrt.
    p.poly([(164,41),(440,5),(519,18),(519,249),(213,275),(164,248)],(40,44,48))
    p.poly([(164,41),(215,57),(215,274),(164,248)],(59,65,69))
    p.poly([(164,41),(440,5),(519,18),(215,57)],(126,132,128))
    p.poly([(215,57),(519,18),(519,248),(215,274)],(105,112,111))
    p.poly([(220,61),(513,24),(513,243),(220,268)],(81,89,90))
    p.poly([(229,57),(492,23),(492,239),(229,253)],(47,54,57))
    p.poly([(239,55),(484,26),(484,232),(239,243)],(26,34,39))
    p.poly([(246,56),(479,30),(479,228),(246,237)],(15,22,31))
    for n in range(12):
        p.line([(174+n*2.6,63+n*.8),(174+n*2.6,137+n*.8)],(37,47,53),1.2)
    for n in range(9):
        p.line([(497,73+n*5),(508,71+n*5)],(45,54,58),2)
    for yy in [177,196]:
        p.oval((496,yy,509,yy+13),(37,46,50))
        p.oval((497,yy,507,yy+10),(124,128,120))
        p.line([(503,yy+4),(505,yy+1)],(64,72,73),1.2)
    p.oval((502,223,506,227),(246,179,95))
    # A desk speaker and stacked tapes are drawn from simple solid shapes.
    p.poly([(52,164),(108,159),(122,168),(122,252),(61,260),(52,254)],(47,52,57))
    p.poly([(62,172),(119,166),(119,251),(62,258)],(110,101,87))
    for x,y,r in [(88,193,10),(91,230,17)]:
        p.oval((x-r,y-r,x+r,y+r),(44,52,56))
        p.oval((x-r*.65,y-r*.65,x+r*.65,y+r*.65),(65,71,71))
        p.oval((x-r*.28,y-r*.28,x+r*.28,y+r*.28),(41,48,53))
    for i,col in enumerate([(107,92,77),(153,136,107),(79,101,105)]):
        x=34+i*5;y=291-i*7
        p.poly([(x,y),(110,y-6),(130,y-2),(52+i*5,y+6)],col)
        p.poly([(52+i*5,y+6),(130,y-2),(130,y+2),(52+i*5,y+10)],(49,58,61))
    p.finish((612,363)).convert('RGB').save(MAIN/'assets/classic-crt.webp',lossless=True,method=6)


def contour(points):
    """Closed Catmull-Rom contour sampled directly in character space."""
    result=[]
    for i,b in enumerate(points):
        a=points[i-1];c=points[(i+1)%len(points)];d=points[(i+2)%len(points)]
        for j in range(12):
            t=j/12
            result.append(tuple(.5*((2*b[k])+(-a[k]+c[k])*t+
                    (2*a[k]-5*b[k]+4*c[k]-d[k])*t*t+
                    (-a[k]+3*b[k]-3*c[k]+d[k])*t*t*t) for k in range(2)))
    return result


def dog_frame(frame,meta,w,h):
    _,_,ground,body_x,body_y=meta
    p=Painter((300,300),3)
    fawn='#cf9670'; sun='#e6ae7d'; chest='#ffe1ad'
    dark='#4a3a39'; shadow='#a26d54'; mask='#685252'
    sleeping=frame in (4,5) or frame>=28
    walking=8<=frame<=11 or 16<=frame<=23
    transition=24<=frame<=27
    eating=frame in (12,13)
    playing=frame in (14,15)
    stride=(frame-16)*pi/4 if frame>=16 else (frame-8)*pi/2
    fold=([.22,.48,.74,1.0][frame-28] if frame>=28 else .88 if sleeping else 0)
    rise=(frame-23)/4 if transition else 1.0 if walking else 0
    g=ground*300-1
    bx=body_x*300
    by=body_y*300
    # A compact seated body gradually lengthens and turns left as the dog rises.
    rx=45+24*rise+7*fold
    ry=min(55-19*fold-5*rise,(g-by)*.91)
    if sleeping:
        by += fold * (g-ry-4-by)
    body_bottom=min(g-4,by+ry)
    body_top=by-ry
    def oval(cx,cy,rx,ry,color):
        p.oval((cx-rx,cy-ry,cx+rx,cy+ry),color)
    def leg(root_x,root_y,foot_x,foot_y,color,near):
        width=9 if near else 7.5
        end=foot_y-4.2
        p.poly(contour([(root_x-width,root_y),(root_x+width,root_y-1),
                        (foot_x+width*.62,end-2),(foot_x+width*.55,end),
                        (foot_x-width*.78,end),(foot_x-width*.85,end-5)]),color)
        oval(foot_x-1.8,end,width+2,4.2,color)
        if near:
            for dx in (-5,-1):
                p.line([(foot_x+dx,end+1),(foot_x+dx+.4,end+3.2)],shadow,.9)
    if walking or transition:
        for pos,near,phase in [(0,False,pi),(1,False,0),(0,True,0),(1,True,pi)]:
            root_x=bx+(-.56 if pos==0 else .58)*rx
            if not near: root_x+=7
            shift=(13 if walking else 5)*sin(stride+phase)
            height=(10 if walking else 0)*max(0,-cos(stride+phase))
            if not near:leg(root_x,by+3,root_x+shift,g-height-3,'#a47860',False)
    # Small upward curled nub and rump shading establish the breed silhouette.
    oval(bx+rx-2,by-12,13,11,shadow)
    oval(bx+rx,by-16,8,7,fawn)
    oval(bx,by,rx,ry,shadow)
    oval(bx-2,by-3,rx-2,ry-3,fawn)
    oval(bx+rx*.18,by-ry*.28,rx*.63,ry*.56,sun)
    if walking or transition:
        for pos,phase in [(0,0),(1,pi)]:
            root_x=bx+(-.58 if pos==0 else .58)*rx
            shift=(13 if walking else 5)*sin(stride+phase)
            height=(10 if walking else 0)*max(0,-cos(stride+phase))
            leg(root_x,by+2,root_x+shift,g-height,(sun if pos==0 else fawn),True)
    elif sleeping:
        oval(bx+3,body_bottom-6,rx*.79,9,shadow)
        for dx in [-14,4]:
            leg(bx+dx,by+ry*.35,bx+dx-3,g,chest,True)
    else:
        for dx in [-24,23]:oval(bx+dx,body_bottom-9,22,15,shadow)
        oval(bx-5,by,27,ry*.86,chest)
        for dx in [-17,13]:leg(bx+dx,by+4,bx+dx-3,g,sun,True)
    hx=bx-4-rise*33-fold*20
    hy=body_top+3+fold*24
    yaw=(-.8 if frame==2 else .72 if frame==3 else -.6 if walking or transition else -.18)
    tilt=(-.12 if frame==2 else .10 if frame==3 else -.05 if frame in (6,7) else .04*fold)
    if eating or playing:
        hx=bx-31
        hy=g-(32 if frame==12 else 47 if frame==13 else 53 if frame==14 else 46)
    if frame==7:hy-=4
    # Tomato-shaped head, rounded bat ears, sparse muzzle and cream blaze.
    def headpoint(x,y):
        return (hx+x*cos(tilt)-y*sin(tilt),hy+x*sin(tilt)+y*cos(tilt))
    def shape(points,color):
        p.poly([headpoint(x,y) for x,y in contour(points)],color)
    def mark(x,y,rx,ry,color):
        p.poly([headpoint(x+rx*cos(i*pi/24),y+ry*sin(i*pi/24)) for i in range(48)],color)
    def stroke(points,color,width):
        p.line([headpoint(x,y) for x,y in points],color,width)
    for sign in (-1,1):
        earheight=8*fold + (4 if frame==7 and sign==1 else 0)
        def ear(points,color):
            shape([(sign*x,y+earheight) for x,y in points],color)
        ear([(18,-20),(22,-46),(31,-60),(40,-60),(46,-48),(48,-29),(40,-9)],shadow)
        ear([(21,-18),(24,-45),(32,-57),(39,-56),(44,-43),(44,-26),(39,-12)],sun)
        ear([(25,-20),(28,-41),(34,-50),(38,-48),(41,-38),(40,-25),(35,-14)],'#b98178')
        ear([(31,-21),(33,-34),(36,-39),(38,-32),(36,-23)],'#a56d65')
    mark(0,17,37,15,'#336b70')
    mark(-4,24,5,6,'#e4b961')
    shape([(-42,-15),(-30,-33),(-10,-38),(10,-38),(30,-33),(42,-16),
           (43,4),(36,19),(18,27),(-4,28),(-29,22),(-41,12)],fawn)
    shape([(-36,-13),(-27,-31),(-8,-35),(10,-34),(30,-28),(38,-11),
           (34,0),(14,12),(-18,12),(-36,2)],sun)
    face=yaw*11
    shape([(face-6,-33),(face,-36),(face+5,-31),(face+4,-21),(face+7,-10),
           (face+4,-2),(face-3,-3),(face-4,-15)],chest)
    closed=frame in (1,4,5,31) or (sleeping and fold>.68)
    for sign in (-1,1):
        ex=face+sign*(19-(2 if sign*yaw>0 else 0))
        mark(ex,-7,10,9,shadow)
        if closed or frame in (6,7):
            stroke([(ex-6,-6),(ex-3,-8),(ex,-8.7),(ex+3,-8),(ex+6,-6)],dark,2.1)
        else:
            mark(ex,-7,6.1,6.8,'#3b3336')
            mark(ex-1.7,-9.5,1.9,2.0,'#fff4d6')
        stroke([(ex-5,-19),(ex,-20.5),(ex+4,-19.5)],'#ad7959',1.7)
    mark(face,7,22,13,mask)
    mark(face-7,9,11,8,'#8b6f68');mark(face+7,9,11,8,'#8b6f68')
    mark(face,2,8.4,5.2,'#3e3638')
    mark(face-2,1,3.4,1.3,'#675d5c')
    stroke([(face,6),(face,10),(face-3,12)],dark,1.4)
    stroke([(face,10),(face+3,12)],dark,1.4)
    for xx in [-12,-8,8,12]:mark(face+xx,9+(abs(xx)%3),.85,.85,dark)
    if frame in (6,7,12):mark(face+2,15,4.2,3.8,'#de8b87')
    if eating:
        cx=hx-4
        p.poly(contour([(cx-20,g-10),(cx+23,g-10),(cx+19,g-2),
                        (cx+13,g),(cx-16,g),(cx-20,g-3)]),'#32737b')
        oval(cx,g-10,22,4.7,'#88bdba')
        for dx in [-9,0,8]:oval(cx+dx,g-10-abs(dx%3),4,2.8,'#a47246')
    if playing:
        cx=hx-(17 if frame==14 else 32);cy=g-(15 if frame==14 else 23)
        oval(cx,cy,14,14,'#d5775e')
        p.line([(cx-9,cy-8),(cx-1,cy-5),(cx+5,cy+1),(cx+10,cy+7)],'#f4c283',3)
        oval(cx-5,cy-6,3,2,'#f3c5a0')
    return p.finish((w,h))


def atlases():
    lines=(MAIN/'resources/flippet/fawn-v4.properties').read_text().splitlines()
    frames={int(key.split('.')[1]):list(map(float,val.split(',')[:5]))
            for line in lines if line.startswith('frame.') for key,val in [line.split('=',1)]}
    assert set(frames)==set(range(32))
    n=1254
    for sheet,name in enumerate(['flippet_fawn_atlas.png','flippet_motion_atlas.png']):
        atlas=Image.new('RGBA',(n,n))
        for cell in range(16):
            col,row=cell%4,cell//4
            x0,y0=col*n//4,row*n//4
            w,h=(col+1)*n//4-x0,(row+1)*n//4-y0
            frame=sheet*16+cell
            sprite=dog_frame(frame,frames[frame],w,h)
            alpha=sprite.getchannel('A')
            left,top,right,bottom=alpha.point(lambda v:255 if v>80 else 0).getbbox()
            assert 2<left<right<w-2 and 2<top<bottom<h-2, (frame,'edge',left,top,right,bottom)
            assert abs(bottom-frames[frame][2]*h)<5,(frame,'ground',bottom)
            atlas.paste(sprite,(x0,y0))
        atlas.save(DRAWABLE/name)


if __name__=='__main__':
    DRAWABLE.mkdir(parents=True,exist_ok=True)
    (MAIN/"assets").mkdir(parents=True,exist_ok=True)
    # Leave the supplied wallpaper intact. coast() only recreates the retired artwork.
    crt()
    atlases()
