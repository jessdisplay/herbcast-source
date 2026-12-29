from PIL import Image
import glob
def sheet(ns,o,h=1150):
    ims=[Image.open(glob.glob(f'/home/claude/test/s3/{n}-*.png')[0]).convert('RGB') for n in ns]; ims=[i.resize((round(i.width*h/i.height),h)) for i in ims]
    s=Image.new('RGB',(sum(i.width+14 for i in ims),h),(210,210,210)); x=0
    for i in ims: s.paste(i,(x,0)); x+=i.width+14
    s.save(f'/home/claude/test/s3/{o}.png')
for ns,o in(([0,1,2],'A'),([3,4,5],'B'),([6,7,8],'C'),([9,10,11],'D'),([12,13,14],'E'),([20,30,21,31],'F')): sheet(ns,o)
