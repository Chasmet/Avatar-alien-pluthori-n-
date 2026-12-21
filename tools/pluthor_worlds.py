"""Offline procedural scenery for Pluthor. No network or source pictures.
All coordinates (including the moving Android overlays) are in 900 x 1600 units.
"""
from pathlib import Path
import math
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

W, H = 900, 1600
Y, X = np.ogrid[:H, :W]
Y, X = Y.astype('f'), X.astype('f')


def unit(x):
    return np.clip(x, 0, 1)


def tint(value, rgb):
    return value[..., None] * np.array(rgb, dtype='f')


def noise(rng, columns, rows, width=W, height=H):
    field = rng.standard_normal((rows, columns), dtype='f')
    return np.asarray(Image.fromarray(field).resize((width, height), Image.Resampling.BICUBIC))


def fractal(rng, x, y, layers=6, decay=.58):
    return sum(decay**i * noise(rng, x << i, y << i) for i in range(layers))


def halo(x, y, width, height, exponent=1):
    return np.exp(-(((X-x)/width)**2 + ((Y-y)/height)**2)**exponent)


def lights(image, layer, radius, bloom=1):
    image += np.asarray(layer)
    image += np.asarray(layer.filter(ImageFilter.GaussianBlur(radius))) * bloom


def sky(rng, horizon, colors, glow, sun):
    t = unit(Y/horizon)
    nebula = fractal(rng, 4, 9)
    dust = np.exp(-np.abs((Y-500+.72*X)/130 + nebula*.29))
    pixels = tint(1-t, colors[0]) + tint(t, colors[1]) + tint(t**4, colors[2])
    pixels = pixels + tint(dust*(.78+.22*nebula)+.07*nebula, glow)
    pixels += tint(halo(*sun, 390, 350), glow)
    stars = Image.new("RGB", (W, H))
    pen = ImageDraw.Draw(stars)
    for i in range(2200):
        x, y = rng.integers([W, horizon])
        b = int(rng.uniform(40, 240)*(1-y/horizon)**.75)
        pen.point((x, y), (b, b, b))
        if i%45 == 0:
            pen.line((x-3, y, x+3, y), (b//2,)*3)
            pen.line((x, y-5, x, y+5), (b//2,)*3)
            pen.ellipse((x-1, y-1, x+1, y+1), (b,)*3)
    lights(pixels, stars, 3, 2)
    return pixels


def ranges(rng, pixels, layers, horizon, color, accent):
    """Ridgelines with receding aerial perspective and broken rock strata."""
    # Project successive height fields toward the camera. Use a depth buffer
    # per column to keep only the nearest slope at each row of the picture.
    rows = 256
    z = np.linspace(0,1,rows,dtype='f')[:,None]
    edge = np.abs(X/W - .5)*2
    for j in range(layers):
        rough = sum(.58**i * noise(rng, 9 << i, 3 << i, W, rows) for i in range(7))
        ridge = horizon-186+j*67 - 42*rough - edge**3 * (117+j*25)
        surface = ridge + z*350
        dz, dx = np.gradient(ridge)
        light = (dx*.7+dz*.38+1)/np.sqrt(dx*dx+dz*dz+1)
        depth = (layers-j)/layers
        shade = np.exp(-z*3)
        rock = tint(shade*unit(light)**1.6, accent)
        rock += tint(.08+depth**2*.66+.16*(1-shade)+.035*rough, color)
        visible = np.minimum.accumulate(surface[::-1],axis=0)[::-1]
        for x in range(W):
            start = max(0,int(visible[0,x]))
            idx = np.searchsorted(visible[:,x], Y[start:,0], side='right')
            pixels[start:,x] = rock[np.minimum(idx, rows-1),x]


def iris(rng):
    sea = 1040
    pixels = sky(rng, sea, [(4,9,38), (31,60,145), (70,136,135)],
                 (61,79,132), (740,645))
    # Tilted gas giant. Spherical depth curves the bands at the terminator.
    dx, dy = X-217, Y-447
    u, v = (dx*.934+dy*.357), (dy*.934-dx*.357)
    radius = np.hypot(u, v)
    z = np.sqrt(unit(1-(radius/279)**2))
    fluff = fractal(rng, 7, 45, 5)
    latitude = v + 80*z + 3.2*fluff
    bands = np.sin(latitude*.08)+.48*np.cos(latitude*.29) + .28*fluff
    lambert = unit(.83*u/279+.35*v/279+.16*z)
    planet = tint(.93+.07*bands, (11,24,71)) + tint(lambert*(.93+.14*bands),(125,169,194))
    planet += tint((1-z)**4*(.36+lambert), (128,219,251))
    planet += tint(unit(bands-.15)*lambert,(84,27,10))
    rr = np.hypot(u, v/.23)
    planet *= 1-tint(unit((rr-318)*.2)*unit((481-rr)*.1)*(v<0),(.18,.22,.21))
    pixels += tint(np.exp(-np.abs(radius-279)/34), (31,91,125))
    pixels[:] = np.where((radius<279)[..., None], planet, pixels)
    rings = (.65+.18*np.sin(rr*.13)+.10*np.cos(rr*1.41)+.04*np.sin(rr*3.1))
    rings *= unit((rr-315)/29)*unit((480-rr)/28)*(1-.9*unit(6-np.abs(rr-403)))
    rings += .57*unit(2-np.abs(rr-503))+.36*unit(2-np.abs(rr-515))
    rings *= ((radius>279)|(v>0))
    pixels *= (1-rings[...,None]*.83)
    pixels += tint(rings, (255,226,207))
    pixels += tint(halo(740,645,27,27,.56)+.47*halo(740,645,189,4), (240,240,220))
    pixels += tint(unit(13-np.hypot(X-740,Y-645)),(255,251,235))
    ranges(rng,pixels,5,sea,(45,115,169),(36,94,129))
    # Reflect the actual shore with frequency and amplitude increasing toward camera.
    depth = unit((Y-sea)/560)
    waves = fractal(rng, 8, 155, 4)
    reflected = np.clip(sea*2-Y+(3+35*depth)*waves,0,H-1).astype(int)
    water = pixels[reflected,X.astype(int)]*(.81-.44*depth[...,None])
    water += tint(unit(waves-1.6)*(.25+.75*depth), (29,142,153))
    water += tint(halo(740,1200,80,330)*unit(waves+.3),(78,140,165))
    pixels[sea:] = water[sea:]
    return pixels


def vanta(rng):
    pixels = sky(rng, 1150, [(25,8,35),(159,35,46),(110,121,62)],
                 (103,43,20),(180,644))
    cloud = fractal(rng,5,18)
    pixels += tint(cloud*unit(1-np.abs(Y-540)/460),(19,13,7))
    pixels += tint(halo(175,619,240,230,.58),(245,129,71))
    pixels += tint(unit(64-np.hypot(X-175,Y-619)),(255,230,221))
    # The portal is aligned with the two live counter-rotating tracks.
    r = np.hypot(X-450,Y-773)
    a = np.arctan2(Y-773,X-450)
    band = np.floor(r/12)
    groove = ((a+band*2.7)*11)%1
    copper = (.5+.5*np.cos(a*2+1))*(.36+.13*np.sin(23*band+np.floor(a*11)))
    copper += .06*cloud + .1*unit(1.7-r%12) - .3*unit(1.12-groove*18)
    metal = tint(unit(copper), (148,86,52)) + np.array((15,5,19),dtype='f')
    pixels[:] = np.where(((r>357)&(r<453))[...,None],metal,pixels)
    emission = np.exp(-np.abs(r-359)/6) + .44*np.exp(-np.abs(r-452)/3)
    emission += .55*unit(1.8-np.abs(r-397))*(np.sin(a*80)>.12)
    emission += .66*unit(4-np.abs(r-426))*(np.cos(a*40)>.86)
    emission += .37*np.exp(-np.abs(r-355)/34)
    pixels += tint(emission,(255,116,41))
    ranges(rng,pixels,5,1200,(155,58,50),(88,39,22))
    # Obelisks with inlaid light channels.
    structures = Image.new("RGBA",(W,H))
    pen = ImageDraw.Draw(structures)
    lamps = Image.new("RGB",(W,H))
    ray = ImageDraw.Draw(lamps)
    for i in range(36):
        x = int(rng.integers(10,890))
        w = int(rng.integers(4,20))
        top = int(1140 - 14*w - abs(450-x)*.24)
        if i>33:
            x,w,top = (68,61,605) if i==34 else (813,68,470)
        base = 1250+int(w*3.5)
        pen.polygon([(x-w,base),(x-w*.48,top+w*2.6),(x,top),(x+w*.48,top+w*2.6),(x+w,base)], (18,9,22))
        pen.polygon([(x,base),(x,top),(x+w*.48,top+w*2.6),(x+w,base)], (71,24,26))
        for j in range(2,20):
            y = int(top+w*1.2+j*w*.42)
            ray.line((x-w*.28,y,x-w*.28,y+w*rng.uniform(.09,.39)),(255,122,42),max(1,w//21))
        ray.line((x,top,x+w*.48,top+w*2.6),(245,109,56),max(1,w//25))
    shape = np.asarray(structures)
    pixels[:] = np.where(shape[...,3:]>0,shape[...,:3],pixels)
    lights(pixels, lamps, 6, 3)
    rock = fractal(rng, 9,30)
    ground = Y>1160+rock*19+150*np.sin(X*.0036)
    fire = np.exp(-abs(rock)*17)*unit((Y-1110)/280)
    basalt = tint(unit(.35+.16*rock),(77,24,40)) + tint(fire,(252,91,15))
    pixels[:] = np.where(ground[...,None],basalt,pixels)
    return pixels


def nacre(rng):
    texture = fractal(rng, 7,30)
    rays = (X-687)/(Y+492)
    light = sum(np.cos(rays*f + math.sqrt(f)) for f in (12,38,57,102,137,231,283))
    pixels = tint(np.exp(-Y/940)*(1+.084*light+.044*texture),(16,169,176))
    pixels += tint(halo(637,-75,332,390),(88,146,132))
    pixels += np.array([4,8,38],dtype='f')
    # Float colonies. Radial pleating and filamentary organs light the translucent bells.
    for cx,cy,r in [(450,343,34),(92,525,59),(329,725,45),(685,433,165),(163,666,118)]:
        dx, dy = (X-cx)/r, (Y-cy)/r
        a = np.arctan2(dy,dx)
        rr = np.hypot(dx,dy*1.51)+.018*np.sin(19*a)
        bottom = .06*np.cos(dx*21)
        end = unit((bottom-dy)*19)
        glow = np.exp(-np.abs(rr-1)*23)*end
        glow += np.exp(-np.abs(dy-bottom)*24)*(np.abs(dx)<1)
        glow += unit((1-rr)*20)*end*(.28+.3*np.cos(dx*11+dy*4)**4)
        pixels += tint(halo(cx,cy,r*1.4,r*1.1),(63,4,125))
        pixels += tint(glow,(196,94,211))
        pixels += tint(glow**3,(52,95,82))
        tendrils = Image.new('RGB',(W,H))
        pen = ImageDraw.Draw(tendrils)
        for i in range(41):
            x0 = rng.uniform(-.88,.88)
            length = rng.uniform(.72,2.38)*(1-.55*abs(x0))
            b = int(rng.uniform(31,149))
            phase = rng.uniform(0,6.28)
            for k in range(61):
                h = k/60*length
                x = cx+r*(x0*(1-h*.39)+.051*math.sin(9*h+phase)-.21*h*h)
                y = cy+r*h
                if k:
                    v = int(b*(1-k/61))
                    pen.line((px,py,x,y),(v,v//3,int(v*1.65)),1 if i%7 else 3)
                px,py = x,y
        lights(pixels,tendrils,5,1.3)
    ranges(rng,pixels,5,1370,(4,82,109),(9,72,78))
    corals = Image.new('RGB',(W,H))
    pen = ImageDraw.Draw(corals)

    def branch(x,y,angle,length,level,tone):
        x1,y1 = x+math.sin(angle)*length,y-math.cos(angle)*length
        pen.line((x,y,x1,y1),tuple(int(c*(1-level*.1)) for c in tone),max(1,level**2//3))
        if level == 0:
            pen.ellipse((x1-2,y1-2,x1+2,y1+2),tone)
        else:
            for k in (-1,1):
                branch(x1,y1,angle+rng.uniform(.10,.60)*k,length*rng.uniform(.58,.93),level-1,tone)
    for i in range(32):
        side = 1 if i%2 else -1
        color = [(21,225,199),(91,59,252),(199,58,192)][i%3]
        branch(450-side*rng.uniform(287,500),rng.integers(1080,1710),side*.37,rng.uniform(45,133),6,color)
    for i in range(1700):
        x,y = rng.integers([W,H])
        b = int(rng.integers(38,216))
        pen.ellipse((x,y,x+i%3,y+i%3),(b//2,b,b))
    lights(pixels,corals,6,1.75)
    return pixels


def generate(directory):
    directory.mkdir(parents=True,exist_ok=True)
    for i,(name,render) in enumerate((("iris_sea",iris),("vanta_gate",vanta),("nacre_abyss",nacre))):
        rng = np.random.default_rng(815+i)
        pixels = render(rng)
        # Hold the subject in focus without reducing edge sharpness.
        vignette = .68+.32*halo(450,637,571,858)
        pixels *= vignette[...,None]
        pixels += rng.standard_normal((H,W,1), dtype='f') * 2.25
        target = directory / f"scene_{name}.jpg"
        Image.fromarray(np.clip(pixels,0,255).astype('uint8')).save(
            target, quality=91, subsampling=0, optimize=True)
        print(target.name, target.stat().st_size, W, H)


if __name__ == "__main__":
    generate(Path(__file__).resolve().parents[1]/"app/src/main/res/drawable-nodpi")
