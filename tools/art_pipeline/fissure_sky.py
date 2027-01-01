"""Equirectangular furnace clouds, two overhead planes and forked sheet lightning."""
from pathlib import Path
import random
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
from .common import ASSETS, PREVIEWS, save_png

ENV = ASSETS / 'textures/environment'


def pixelate(im, size, colors=48):
    small = im.resize(size, Image.Resampling.BOX)
    rgb = small.convert('RGB').quantize(colors, dither=Image.Dither.NONE).convert('RGB')
    if 'A' in small.getbands():
        rgb.putalpha(small.getchannel('A'))
    return rgb.resize(im.size, Image.Resampling.NEAREST)


def bolt(seed):
    rng = random.Random(seed)
    mask = Image.new('L', (512, 512))
    pen = ImageDraw.Draw(mask)

    def fork(x, y, drift, length, depth):
        for i in range(length):
            u, v = x + rng.gauss(drift, 9), y + rng.randint(3, 13)
            pen.line((x, y, u, v), int((245-60*depth)*min(1, (length-i)/6)), 3-depth)
            if depth < 2 and i > 2 and rng.random() < .16:
                fork(u, v, rng.choice((-8, 8)), rng.randint(6, 17), depth+1)
            x, y = u, v
    fork(256, 70, 0, 46, 0)
    y,x = np.mgrid[:512,:512]
    halo = 148*np.exp(-((x-256)**2+(y-102+17*np.sin(x/27))**2)/12200)
    for radius, power in ((3, 2.6), (16, 4)):
        halo += np.asarray(mask.filter(ImageFilter.GaussianBlur(radius)))*power
    light = Image.new('RGBA', mask.size, '#FF5122')
    fade = np.clip(np.minimum.reduce([x,511-x,y,511-y])/48,0,1)
    light.putalpha(Image.fromarray(np.minimum(240,halo).astype('uint8')))
    light.paste('#FFF7D8', mask=mask)
    light.putalpha(Image.fromarray((np.asarray(light.getchannel('A'))*fade).astype('uint8')))
    return pixelate(light, (256,256))


def sky():
    source = Image.open(Path(__file__).with_name('sources')/'wrath_storm.png').convert('RGB')
    save_png(source.resize((600,400)), PREVIEWS/'wrath_source.png')
    strip = np.asarray(source.resize((2240,512)),dtype=float)
    t = np.linspace(0,1,192)[None,:,None]
    strip[:,:192] = strip[:,-192:]*(1-t)+strip[:,:192]*t
    dome = np.full((1024,2048,3),[17,8,15],dtype=float)
    y = np.arange(1024)[:,None,None]
    dome[:512] += (strip[:,:2048]-dome[:512])*np.minimum(1,y[:512]/105)
    dome += (np.array([69,25,28])-dome)*np.exp(-((y-512)/62)**2)
    dome[:,-1] = dome[:,0]
    skybox = Image.fromarray(dome.astype('uint8'))
    skybox = pixelate(skybox,(768,384),64)
    skybox.paste(skybox.crop((0,0,1,1024)),(2047,0))
    skybox.paste((69,25,28),(0,511,2048,514))
    save_png(skybox,ENV/'fissure_sky.png')

    # Polar cloud bands around a black sun, with a nearer broken basalt rim.
    y,x = np.mgrid[-256:256,-256:256]/256
    r,a = np.hypot(x,y),np.arctan2(y,x)
    lava = dome[(160+180*r).astype(int), ((a+.92*r)*2047/np.pi).astype(int)%2047]
    edge = r-.36
    flame = np.exp(-np.abs(edge)/.065)*(1+lava[:,:,0]/95)
    sun = lava*.85+flame[:,:,None]*[168,54,12]
    sun[edge<0] = [12,6,12]
    alpha = np.clip((.99-r)*3,0,1)
    corona = Image.fromarray(np.clip(np.dstack((sun,alpha*255)),0,255).astype('uint8'))
    corona = pixelate(corona,(160,160),36)
    save_png(corona,ENV/'fissure_eclipse.png')
    rim = Image.new('RGBA',(512,512))
    pen = ImageDraw.Draw(rim)
    rng = random.Random(523)
    for i in range(36):
        if rng.random() < .28:
            continue
        angle = i*np.pi/18 + rng.uniform(-.025,.025)
        def pt(offset, radius):
            return (256+radius*np.cos(angle+offset),256+radius*np.sin(angle+offset))
        base = rng.randint(153,201)
        tip = pt(.09,base-rng.randint(18,58))
        left,right = pt(0,base),pt(.145,base+7)
        back = pt(.085,base+rng.randint(13,41))
        pen.polygon([left,tip,right,back],'#180C16','#070610')
        pen.polygon([left,tip,back],'#49202A')
        pen.line([left,tip,right],'#FF4C15',3)
        pen.line([left,tip],'#FFCF72',2)
    for i in range(110):
        angle = rng.random()*np.pi*2
        x, y = pt(0,rng.randrange(133,243))
        size = rng.randrange(2,9)
        pen.rectangle((x,y,x+size,y+size),'#291420')
        pen.line((x,y,x+size,y),'#FF8D33',2)
    rim = pixelate(rim,(192,192))
    save_png(rim,ENV/'fissure_shards.png')
    board = skybox.crop((0,0,2048,560)).resize((1024,280)).convert('RGBA')
    preview = Image.new('RGBA',(1024,792),'#231019')
    preview.alpha_composite(board)
    preview.alpha_composite(corona,(0,280))
    preview.alpha_composite(rim,(0,280))
    preview.alpha_composite(skybox.crop((640,0,1152,512)).convert('RGBA'),(512,280))
    for i in range(3):
        flash = bolt(421+i)
        save_png(flash,ENV/f'fissure_bolt_{i}.png')
        if i == 0: preview.alpha_composite(flash,(512,280))
    save_png(preview,PREVIEWS/'fissure_sky.png')
