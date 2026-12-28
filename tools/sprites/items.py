from base import pix
C=dict(k='#1D1512',b='#5A3A1E',B='#8A5A2B',t='#C08A4C',y='#E8C86A',Y='#FBEFB4',w='#FFFFFF',g='#8B8B8B',G='#5C5C5C',l='#CFCFCF',r='#A32323',R='#E64B4B',n='#3F7F2A',N='#6DB33F',u='#2A4C9A',U='#6FA3F0',o='#D8711C',O='#FFB13D',p='#7B3FB0',P='#C08BFF',c='#137A68',C='#59E3CE',m='#EFE0B2',M='#C9B27C',e='#0E8F3F',E='#3BE07A')
I={
'frame':'................/.kkkkkkkkkkkkkk./.kBttttttttttBk./.ktBBBBBBBBBBbk./.ktBmmmmmmmmBbk./.ktBmCCmmCCmBbk./.ktBmCmmmmCmBbk./.ktBmmmmmmmmBbk./.ktBmmmmmmmmBbk./.ktBmCmmmmCmBbk./.ktBmCCmmCCmBbk./.ktBmmmmmmmmBbk./.ktBBBBBBBBBBbk./.kBbbbbbbbbbbBk./.kkkkkkkkkkkkkk.',
'ruler':'............kkk./...........kyyyk/..........kyybtk/.........kyybtk./........kybytk../.......kyybtk.../......kyybtk..../.....kybytk...../....kyybtk....../...kyybtk......./..kybytk......../.kyybtk........./kyybtk........../kyytk.........../.kkk............',
'map':'................/.kkkkkkkkkkkkkk./.kmmmmmmmmmmmMk./.kmRRRRmmmmmmMk./.kmRRRRmUUUUmMk./.kmRRRRmUUUUmMk./.kmmmmmmUUUUmMk./.kmmmmmmUUUUmMk./.kmNNNNNmmmmmMk./.kmNNNNNmOOOmMk./.kmNNNNmmOOOmMk./.kmNNNmmmOOOmMk./.kmmmmmmmmmmmMk./.kMMMMMMMMMMMMk./.kkkkkkkkkkkkkk.',
'chest':'................/................/.kkkkkkkkkkkkkk./.kttttttttttttk./.ktBBBBBBBBBBbk./.ktBBBBBBBBBBbk./.ktBBBBllBBBBbk./.kkkkkklgkkkkkk./.kttttklgkttttk./.ktBBBBkkBBBBbk./.ktBBBBBBBBBBbk./.ktBBBBBBBBBBbk./.ktBBBBBBBBBBbk./.kbbbbbbbbbbbbk./.kkkkkkkkkkkkkk.',
'banner':'......kk......../..kkkkttkkkkkk../..kttttttttttk../..kkRRRRRRRrkk../...kRRRRRRRrk.../...kRwwwwRRrk.../...kRwRRwRRrk.../...kRwwwwRRrk.../...kRRwwRRRrk.../...kRRRRRRRrk.../...kRRkkRRRrk.../...kRkBBkRRrk.../...kk.BB.kkkk.../......BB......../.....kBBk......./.....kkkk.......',
'paint':'................/kkkkkkkkkkkkkkkk/kOOOOOOOOOOOOOok/kOUUUUUUUUUUUUok/kOUUUUUUUUYYUUok/kOUUUwUUUUYYUUok/kOUUwwwUUUUUUUok/kOUwwwlwUUwUUUok/kOUglwlggUwwUUok/kONgggggNNlgNNok/kONNNNNNNNNNNNok/kOnNNNnNNNNnNNok/kOnnnnnnnnnnnnok/kooooooooooooook/kkkkkkkkkkkkkkkk',
'book':'..........kk..../.........kwwk.../........kwlwk.../.kkkkkkkwlwk..../.kBmmmmkwlk...../.kBmMMkwwkkkkk../.kBmmmkwkmmmBk../.kBmMMkkMMMmBk../.kBmmmmBmmmmBk../.kBmMMmBmMMmBk../.kBmmmmBmmmmBk../.kBmMMmBmMMmBk../.kBmmmmBmmmmBk../.kBBBBBbBBBBBk../.kkkkkkkkkkkkk..',
'lever':'............kk../...........kttk./..........ktBk../.........ktBk.../........ktBk..../.......ktBk...../......ktBk....../......kBk......./...kkkkkkkkkk.../..kllgglggllgk../..klgggGgggggk../..kgGgggglgGgk../..klgglggggggk../..kGGGGGGGGGGk../...kkkkkkkkkk...',
'tag':'................/.........kkkk.../........kYYYmk../.......kYkkYmk../......kYYkkYmk../.....kYYYYYmk.../....kYMMYYmk..../...kYYYMYmk...../..kYYMYYmk....../..kYYYYmk......./...kYYmk......../....kkk.........',
'lava':'................/....kkkkkkkk..../...kOOOOOOOOk.../..klOoooOOooOk../..klwOOOOoOOgk../..kllkkkkkkggk../..kllllllgggGk../...klllllggGk.../...klllllggGk.../...kllllgggGk.../....kllllgGk..../....klllggGk..../....kllggGGk..../.....kkkkkk.....',
'eye':'................/.....kkkkkk...../...kkceeeeckk.../..kceEEEEEEeck../..keEECCCCEEek../.kceECCkkCCEeck./.keECCkkkkCCEek./.keECkkwkkkCEek./.keECkkkkkkCEek./.keECCkkkkCCEek./.kceECCkkCCEeck./..keEECCCCEEek../..kceEEEEEEeck../...kkceeeeckk.../.....kkkkkk.....',
'compass':'................/.....kkkkkk...../...kkllllllkk.../..kllggggggGgk../..klgggRgggGGk../.klgggRRggggGGk./.klgggRRggggGGk./.klggggRRgggGGk./.klgggglllggGGk./.klgggggllggGGk./.klgggggglggGGk./..kgggggggggGk../..kGGggggggGGk../...kkGGGGGGkk.../.....kkkkkk.....',
'anvil':'................/................/.kkkkkkkkkkkkkk./kllllllllllllllk/kgggggggggggggGk/.kkGggggggggGkk./...kkkgggGkkk.../.....kgggGk...../.....kgggGk...../.....kgggGk...../....kkgggGkk..../..kkggggggGGkk../..klllllllllgk../..kgggggggGGGk../..kkkkkkkkkkkk..',
'piston':'................/.kkkkkkkkkkkkkk./.kttttttttttttk./.kBBBBBBBBBBBBk./.kbbbbbbbbbbbbk./.kkkkkkttkkkkkk./......kttk....../......kttk....../.kkkkkkttkkkkkk./.kllllllllllllk./.klgggggggggGGk./.klgggGggggggGk./.klgggggggGggGk./.kGGGGGGGGGGGGk./.kkkkkkkkkkkkkk.',
'feather':'.............kk./...........kkwwk/.........kkwwlwk/........kwwwlwlk/.......kwwwlwlk./......kwwwlwlk../.....kwwwlwlk.../....kwwwlwlk..../....kwwlwlk...../...kkwlwlk....../...kllllk......./..kBkkkk......../.kBk............/kBk............./kk..............',
'dye':'................/................/......kkk......./....kkQQQkk...../...kQQqqqqqkk.../..kQqqqqqqqqqk../..kQqqQqqqqqqk../.kQqqqqqqzqqqzk./.kQqqqqqqqqqqzk./.kqqzqqqqqqqzzk./.kqqqqqqqzqqzzk./..kqqqqqqqqzzk../...kkzzzzzzkk.../.....kkkkkk.....',
'paper':'................/....kkkkkkkkk.../....kwwwwwwwk.../..kkkwlllllwk.../..kwkwwwwwwlk.../..kwkwllllwlk.../..kwkwwwwwwlk.../..kwkwlllllwk.../..kwkwwwwwwlk.../..kwkwlllwwlk.../..kwkllllllgk.../..kwkkkkkkkkk.../..kllllllgk...../..kkkkkkkkk.....',
'emerald':'................/......kkkk....../....kkEEEEkk..../...kEEwwEEEek.../..kEEwEEEEEeek../..kEwEEEEEEeek../..kEwEEEEEEeek../..kEEEEEEEEeek../..kEEEEEEEEeek../..kEEEEEEEEeek../..kEEEEEEEeeek../..keEEEEEeeeek../...keeeeeeeek.../....kkeeeekk..../......kkkk......',
'grass':'................/.kkkkkkkkkkkkkk./.kNNnNNNNnNNNNk./.kNNNNnNNNNNnNk./.knNnnNnnNnNnnk./.knBnBBnBBnBBnk./.kBBBtBBBBBtBBk./.kBtBBBbBBBBBBk./.kBBBBBBBtBBbBk./.kBbBBtBBBBBBBk./.kBBBBBBBBbBtBk./.kBBtBBbBBBBBBk./.kBBBBBBBBBBBBk./.kbbbbbbbbbbbbk./.kkkkkkkkkkkkkk.',
'clock':'................/.....kkkkkk...../...kkYYYYYYkk.../..kYyyyyyyyyOk../..kyUUUUUUUUOk../.kYyUUYYUUUUyOk./.kYyUUYYUUUUyOk./.kYyUUUUUUUUyOk./.kYykkkkkkkkyOk./.kYyuuuuuuuuyOk./.kYyuuuuuuwuyOk./..kyuuuuuuuuOk../..kOyyyyyyyyok../...kkOOOOOOkk.../.....kkkkkk.....',
'lampon':'kkkkkkkkkkkkkkkk/kttttttttttttttk/ktYYYYyttyYYYYtk/ktYwwYyttyYwwYtk/ktYwwYYttYYwwYtk/ktYYYYYYYYYYYYtk/ktyyYYYwwYYYyytk/ktttttYwwYtttttk/ktttttYwwYtttttk/ktyyYYYwwYYYyytk/ktYYYYYYYYYYYYtk/ktYwwYYttYYwwYtk/ktYwwYyttyYwwYtk/ktYYYYyttyYYYYtk/kttttttttttttttk/kkkkkkkkkkkkkkkk',
}
I['brush']='............kkk./...........kYYyk/...Y......kYYyyk/..YwY....kkyyyk./...Y....klgkyk../.......klgGkk.../......klgGk...../.....kkgGk....../....ktBkk......./...ktBbk......../..ktBbk.....Y.../.ktBbk.....YwY../ktBbk.......Y.../kBbk............/.kk............./................'
I['lampoff']=I['lampon'].translate(str.maketrans('tyYw','bBBt')).replace('B','B')
def rope():
    g=[['.']*16 for _ in range(16)]
    P=[(3,4),(9,1),(13,7),(10,13),(3,12)]
    for (x0,y0),(x1,y1) in zip(P,P[1:]+P[:1]):
        n=max(abs(x1-x0),abs(y1-y0))
        for i in range(n+1):
            x=round(x0+(x1-x0)*i/n); y=round(y0+(y1-y0)*i/n); g[y][x]='t' if i%2 else 'y'
            if y+1<16 and g[y+1][x]=='.': g[y+1][x]='b'
    for x,y in P:
        for a in (-1,0,1):
            for b in (-1,0,1):
                if 0<=y+b<16 and 0<=x+a<16: g[y+b][x+a]='k' if abs(a)+abs(b)==2 else 'O'
    return '/'.join(''.join(r) for r in g)
I['rope']=rope()
I['chunk']='/'.join(''.join('k' if x%5==0 or y%5==0 else ('N' if (x//5+y//5)%2 else 'n') for x in range(16)) for y in range(16))
# The tool's button on the map and, enlarged, the mod's own icon.
I['tool']='kkkkk......kkkkk/kwwwkkkkkkkkwwwk/kwkwCCCCCCCCwkwk/kwwwNNNNNNUUwwwk/kkCNNnNNNUUUUCkk/.kCNnnnNNUUuUCk./.kCNNnNNmUUUUCk./.kCNNNNNmmUUUCk./.kCNNNNNNmmmmCk./.kCNRNNNNNNNNCk./.kCNNNNNNNnNNCk./kkCNNNNNNnnnNCkk/kwwwNNNNNNnNwwwk/kwkwCCCCCCCCwkwk/kwwwkkkkkkkkwwwk/kkkkk......kkkkk'
def shade(c,k):
    r,g,b=(int(c[i:i+2],16) for i in (1,3,5)); f=lambda v:max(0,min(255,round(v*k if k<=1 else v+(255-v)*(k-1)))); return '#%02X%02X%02X'%(f(r),f(g),f(b))
def it(n,s=2,col=None,style=''):
    pal=dict(C)
    if n=='dye': pal.update(q=col,Q=shade(col,1.45),z=shade(col,.68))
    if n=='water': n='lava'; pal.update(O=C['U'],o=C['u'])
    if n=='eyeoff': n='eye'; pal.update(c='#4A4A4A',e='#6A6A6A',E='#8E8E8E',C='#B5B5B5')
    if n=='banner' and col: pal.update(R=col,r=shade(col,.7),w='#1D1512' if col not in('#A32323',) else '#fff')
    return pix(I[n],s,pal,style=style)
I['spy']='/'.join(['................','....kkkkk.......','..kkylllykk.....','..kyUUUUUyk.....','.kyUwwUUUUyk....','.klUwUUUUUlk....','.klUUUUUUUlk....','.klUUUUUUulk....','.kyUUUUUuuyk....','..kyUUuuuyk.....','..kkylllykkk....','....kkkkkkttk...','..........ktBk..','...........ktBk.','............kBk.','.............k..'])
