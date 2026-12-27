"""Bake named, editable player tracks for the stock vehicles.

A score entry is time (percent of that specific action) followed by the
contact or gesture. Upper/lower case is significant. Only the rider track
is replaced. Stock access, weight, hatch, door and gameplay markers stay
with their own mechanical timeline. Run with Python 3.10+, no dependencies.
"""
from pathlib import Path
from math import sin, cos, pi, radians, degrees, hypot, atan2, acos
import json
from copy import deepcopy

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT/'common/src/main/resources/assets/superbwarfare_boarding/animations'
INTERACTIONS = 'interactive_animation:interactions'
BONES = ('head', 'body', 'left_arm', 'right_arm', 'left_leg', 'right_leg')


def read(name):
    return json.loads((ASSETS/(name + '.animation.json')).read_text(encoding='utf8'))


def write(name, data):
    (ASSETS/(name + '.animation.json')).write_text(json.dumps(data, separators=(',', ':'))+'\n', encoding='utf8')


def clamp(v):
    return max(0., min(1., v))


def smooth(v):
    v = clamp(v)
    return v*v*(3-2*v)


def mix(a, b, alpha):
    return a+(b-a)*alpha


def track(poses, length):
    bones = {'interactive_animation:root': {'position': [0, 0, 0]}}
    for name in BONES:
        bones[name] = {'position': {}, 'rotation': {}}
        if name != 'head':
            bones[name]['bend'] = {}
    for tick, frame in sorted(poses.items()):
        t = str(round(tick*length, 5))
        for name, part in zip(BONES, frame, strict=True):
            for channel, value in zip(bones[name].values(), part, strict=True):
                channel[t] = [round(x, 3) if round(x, 3) != int(round(x, 3)) else int(round(x, 3)) for x in value]
    return bones


def rotate(v, pitch, yaw, roll):
    x, y, z = v
    p, q, r = map(radians, (pitch, yaw, roll))
    y, z = y*cos(p)-z*sin(p), z*cos(p)+y*sin(p)
    x, z = x*cos(q)+z*sin(q), z*cos(q)-x*sin(q)
    return x*cos(r)-y*sin(r), y*cos(r)+x*sin(r), z


def pose(lean, twist, look, hip, pitch, roll, shift, left, right, lead, trail):
    # PAL has six independent roots. Solve the waist and rib cage first,
    # then carry the head, jacket and sleeve anchors with the upper spine.
    root = (lean*.59, twist*.27, roll*.38)
    chest = (lean*.41, twist*.73, roll*.62)
    def anchor(x, y):
        upper = rotate((x, y-6, 0), *chest) if y < 6 else (x, y-6, 0)
        a, b, c = rotate((upper[0], upper[1]-6, upper[2]), *root)
        return shift+a-x, hip+y-12-b, c
    at = rotate((0, -12, 0), *root)
    out = [(anchor(0, 0), (pitch, look, roll*.24)),
           ((shift+at[0], hip-12-at[1], at[2]), root, (-chest[0], chest[1], chest[2]))]
    for sign, (lift, elbow, flare) in ((1, left), (-1, right)):
        # Close towards the chest on flexion. Keep the elbow outside the ribs.
        tuck = min(elbow*.078, flare*.61)
        out.append((anchor(sign*5, 2), (lift, twist*.52+sign*flare*.32, -sign*flare),
                    (-elbow, sign*tuck*.54, sign*tuck)))
    for sign, (thigh, knee, spread) in ((1, lead), (-1, trail)):
        out.append((anchor(sign*1.9, 12), (thigh, twist*.14, -sign*spread),
                    (knee, -sign*min(knee*.025, spread*.5), sign*spread*.34)))
    return out


def stride_sample(keys, phase):
    # Periodic cubic with slope limiting at the ankle reversals.
    index = phase % 1 * len(keys)
    i, f = int(index), index-int(index)
    a, b, c, d = (keys[n % len(keys)] for n in (i-1, i, i+1, i+2))
    def slope(x, y):
        return 0 if x*y <= 0 else 2*x*y/(x+y)
    return b + (c-b)*smooth(f) + f*(1-f)*((1-f)*slope(b-a,c-b)-f*slope(c-b,d-c))


def gait(t, cycles, running):
    # Zero is single support. On the push-off the shin trails the hip;
    # it only unfolds once the recovering thigh has travelled forward.
    phase = t*cycles
    gain = smooth(min(t, 1-t)/min(.25,.38/cycles))
    a = 2*pi*phase
    if running:
        thigh = (-15, 16, 28, 8, -28, -52, -46, -35)
        knee = (30, 17, 33, 61, 66, 49, 24, 12)
        upper = (27, 0, -20, -14, 8, 39, 52, 48)
        elbow = (55, 63, 71, 66, 57, 46, 41, 46)
    else:
        thigh = (-8, 9, 20, 12, -14, -29, -30, -23)
        knee = (16, 9, 9, 21, 38, 28, 16, 8)
        upper = (3, -11, -18, -12, 2, 19, 24, 17)
        elbow = (13, 16, 18, 17, 13, 9, 8, 10)
    def leg(p):
        return (gain*stride_sample(thigh,p), gain*stride_sample(knee,p), 1.0*gain)
    def arm(p):
        return (gain*stride_sample(upper,p-.036), gain*stride_sample(elbow,p-.076),
                3.6+gain*((5.4 if running else 2.4)+.8*cos(p*2*pi)))
    # PAL position is in model pixels. Keep the supporting boot on the
    # surface, including the two-pixel toe. Permit a short flight after push-off.
    left, right = leg(phase), leg(phase+.5)
    def sole(part):
        hip, bend, _ = part
        shin = radians(hip+bend)
        return 6*(cos(radians(hip))+cos(shin)) + 2*abs(sin(shin))
    y = max(sole(left),sole(right))-12
    if running:
        y += gain*.48*max(0,-cos(4*pi*phase))**2
    return pose(gain*((8.2 if running else 2.5)+.84*cos(2*a-.36)),
                -(8 if running else 5.6)*gain*sin(a-.32), gain*sin(a-.62), y,
                gain*(.6+.5*cos(2*a)), 1.62*gain*cos(a-.14), gain*.43*cos(a+.15),
                arm(phase), arm(phase+.5), left, right)


def approach():
    data = read('boarding_approach')
    for key, anim in data['animations'].items():
        running = '.run_' in key
        count = int(key.split('_')[-1])
        sec = anim['animation_length']
        frames = count*24
        poses = {i/frames: gait(i/frames, count, running) for i in range(frames+1)}
        rider = data[INTERACTIONS][key]['participants'][0]
        rider['bones'] = track(poses, sec)
        anim['timeline'] = {str(round((i+.53)*sec/(count*2), 5)): 'footstep' for i in range(count*2)}
        anim['timeline'][str(sec)] = 'enter'
    write('boarding_approach', data)


# Torso (pitch, twist, gaze, squat, nod, roll, lateral load),
# near/far arm (raise, curl, spread), near/far leg (raise, flex, spread).
# Contacts distinguish boot, shin, palm and grip. Subsequent poses never
# hold both boots up in a running stride.
idle = (0,5,4)
rest = (0,0,1)
toe = (-12,18,3)
planted = (-22,34,3)
foot = (-60,61,5)
knee = (-83,91,7)
grip = (-67,24,8)
reach = (-106,17,7)
seat = (-76,72,6)
stick = (-32,38,5)
keys = {
    'grip': ((12,3,8,-1.11,4,2,.4), (-54,23,8), (-48,32,9), planted, toe),
    'still': ((0,0,0,0,0,0,0), idle, idle, rest, rest),
    'look': ((4,7,22,-.28,-8,1,.2), (-9,14,6), idle, toe, rest),
    'check': ((8,-12,-33,-.58,16,-3,-.6), (-35,24,9), (9,18,5), planted, toe),
    'pull': ((3,-14,-20,-.85,5,-4,-.61), (-29,55,23), (15,11,7), (9,8,2), planted),
    'latch': ((9,13,18,-.75,8,4,.66), (-64,16,16), (-6,9,4), toe, planted),
    'post': ((12,8,14,-1.02,-9,4,.61), reach, (-34,29,7), toe, planted),
    'bar': ((8,4,7,-.9,-15,1,0), reach, grip, planted, toe),
    'plant': ((12,-8,-10,-1.42,7,-5,-.85), grip, (-97,17,8), foot, toe),
    'rung': ((10,6,9,-1,-9,3,.53), (-58,42,7), reach, (-58,74,4), (-9,17,3)),
    'load': ((13,-4,0,-1.16,-4,-3,-.47), (-47,54,8), (-86,27,7), (-36,46,4), (-26,40,3)),
    'high': ((15,8,12,-1.64,8,4,.81), (-46,48,7), reach, knee, toe),
    'sill': ((20,12,18,-2.4,13,4,.80), (-44,32,13), (-52,20,11), (-74,83,9), planted),
    'push': ((22,4,12,-2.8,15,0,0), (-28,39,13), (-40,29,15), (-57,74,6), (-39,57,9)),
    'brace': ((16,9,6,-2.4,12,3,.74), (-25,37,17), (-50,36,8), (-37,60,6), planted),
    'across': ((19,-12,-16,-2.32,12,-7,-.96), (-31,24,18), (-55,24,10), (-86,88,24), (-18,24,7)),
    'straddle': ((14,-13,-21,-2.87,6,-5,-.68), (-33,20,24), (-51,28,10), (-68,69,18), (-66,89,11)),
    'swing': ((18,16,17,-1.23,5,9,.74), (-47,34,7), (-54,26,9), (19,47,56), planted),
    'saddle': ((17,3,5,-2.45,3,1,0), (-51,27,7), (-52,23,7), (-64,74,22), (-54,68,19)),
    'duck': ((26,-9,-16,-2.92,17,-5,-.91), (-53,31,9), (-17,34,19), (-63,81,5), (-32,56,6)),
    'duckstep': ((22,7,12,-2.45,12,5,.61), (-15,26,10), (-46,28,10), (-25,38,5), (-58,77,5)),
    'walk': ((6,-7,-5,-.64,4,-2,-.44), (14,14,4), (-21,19,5), (-29,21,2), (17,10,2)),
    'settle': ((12,7,18,-3.65,6,2,.32), (-21,31,15), stick, (-69,74,9), seat),
    'belt': ((14,11,16,-3.6,22,3,.42), (-17,67,2), (-19,56,3), seat, seat),
    'close': ((10,13,31,-3.16,-7,7,.8), (-72,24,32), stick, seat, seat),
    'roof': ((6,10,21,-3.2,-18,4,.64), (-127,16,14), stick, seat, seat),
    'catch': ((8,5,15,-3.21,-9,2,.38), (-93,42,11), stick, seat, seat),
    'shut': ((7,9,15,-3.24,4,4,.47), (-34,42,14), stick, seat, seat),
    'seated': ((3.5,0,0,-3.2,0,0,0), stick, stick, seat, seat),
    'turn': ((9,20,44,-2.48,9,6,.93), (-22,31,17), (-27,44,12), (-46,65,18), seat),
    'land': ((16,1,0,-2.04,13,0,0), (14,20,15), (9,17,13), (-33,55,4), (-24,42,3)),
    'back': ((4,12,24,-.67,9,4,.4), (-14,23,13), (-16,21,9), (11,13,5), (-25,24,4)),
    'rail': ((10,-8,-12,-1.3,10,-6,-.54), (-59,19,13), (9,18,31), foot, toe),
    'balance': ((7,5,8,-1.4,8,7,.83), (-11,15,39), (-23,22,33), toe, foot),
    'aim': ((18,5,0,-3.24,1,3,.56), (-44,28,8), (-36,43,5), (-75,69,12), seat),
    'wheel': ((12,0,0,-3.26,5,0,0), (5,29,11), (5,29,11), seat, seat),
}

# Bare tokens use the near hand/boot. A leading '-' swaps the reaching side.
# Roll, wrist height and lead foot are measured independently for each score.
scores = {}


def vehicle(model, variants, side, arm, lean, board, leave):
    assert model not in scores
    scores[model] = (variants.split(), side, arm, lean, board, leave)


# Superb Warfare. Crew transfer at wing root, service wheel, rear ramp or deck.
vehicle('j_16','cockpit',1,4,2,
    '4bar 9plant 14-rung 19rung 24-rung 29rung 34-rung 39high 44push 48walk 53-walk 58walk 62latch 67brace 72across 77straddle 83duck 87settle 90roof 94catch 97shut',
    '6catch 13roof 16turn 22push 28straddle 34-across 38brace 42post 49pull 53check 57-walk 62walk 66-plant 70bar 74-rung 78rung 82-rung 86rung 90-plant 94land')
vehicle('a_10a','cockpit',-1,1,3,
    '6post 12rung 18-rung 24rung 30-rung 36high 41sill 46walk 51-walk 57latch 64push 70-across 76straddle 81duck 86settle 90roof 94catch 97shut',
    '5shut 12roof 16turn 22brace 28-across 36sill 40post 48pull 52look 57walk 63-walk 68high 73-rung 78rung 84-rung 90plant 94land')
vehicle('ju_87','ju87_cockpit',1,-3,4,
    '7look 13post 19plant 26-high 33push 38walk 43-walk 50latch 57pull 63brace 70-across 77straddle 84settle 89close 94shut',
    '6close 13catch 16turn 24push 30straddle 36-across 42latch 49-pull 55walk 61-walk 68high 75-rung 82plant 89land 94back')
vehicle('mi_28','mi28_door',-1,3,2,
    '6bar 15plant 22-high 29push 34brace 39latch 47pull 54post 60high 67across 73duck 79straddle 85settle 89close 95shut',
    '4shut 11close 16turn 23duck 32-across 39brace 44latch 52pull 60check 67plant 74-high 83plant 90land')
vehicle('ah_6','step',1,2,0,
    '10look 23post 34plant 47-across 60duck 72settle 80belt',
    '8turn 19brace 34-across 45plant 59-back 75land 88check')
vehicle('ac_130h','ladder deck',1,7,2,
    '8bar 16-rung 23rung 31-rung 38rung 45-rung 53rung 60high 66sill 73duckstep 79-walk 84settle',
    '9turn 17duckstep 23duck 31sill 37high 44-rung 51rung 58-rung 65rung 72-rung 80plant 89land')
vehicle('kirov','ladder deck',-1,9,-1,
    '9look 16bar 22rung 30-rung 38rung 46-rung 53rung 60-rung 68high 74push 80walk 84settle',
    '8turn 16push 24brace 32back 40post 48rung 56-rung 64rung 72-rung 82plant 90land 95look')
vehicle('happiest_ghast','ghast_climb deck',-1,5,1,
    '9look 15bar 20rung 27-rung 34rung 41-rung 48rung 55-rung 62rung 69high 75push 83balance 89saddle',
    '9turn 16saddle 22-across 30sill 36bar 43rung 50-rung 57rung 64-rung 71rung 79-rung 86plant 92land')
vehicle('air_sheep','ghast_climb deck',1,1,3,
    '7look 13post 18plant 24rung 30-rung 36rung 42-rung 48rung 54-rung 60high 68sill 75-across 82swing 90saddle',
    '8saddle 15-swing 22sill 29balance 36plant 43-rung 50rung 57-rung 64rung 71-rung 78rung 85-plant 92land')
vehicle('speedboat','deck',1,-1,1,
    '10check 18latch 28rail 39balance 49-rail 57duckstep 68brace 77settle',
    '9turn 19push 31balance 40-rail 49balance 59rail 68back 78land 90look')
vehicle('tiny_speedboat','deck',-1,-5,4,
    '9look 19brace 29rail 37-across 45balance 56duck 66push 75settle',
    '9turn 18push 27brace 36-across 46balance 57rail 67land 78back 88check')
vehicle('wheel_chair','chair',-1,-6,0,
    '10look 24check 36back 48-brace 58push 68settle 76wheel 83wheel',
    '7wheel 14brace 27push 43plant 57-plant 69back 81check')
vehicle('tom_6','step',-1,1,-2,
    '12check 23bar 33plant 45-high 54saddle 66settle 76aim',
    '9aim 18turn 31saddle 45-plant 58plant 75land 86back')
vehicle('kv_16','step',1,6,3,
    '12post 22plant 33-high 46sill 55across 65brace 76settle',
    '9turn 21push 33-across 44high 55-plant 68back 77land')
vehicle('tow','step',-1,-4,4,
    '11check 22back 33plant 43duck 55brace 66settle 77aim',
    '9aim 20turn 31brace 45push 56plant 67-back 78check')
vehicle('hpj_11','step',1,7,2,
    '9look 19post 32plant 41high 51push 63duckstep 75aim',
    '9turn 20duckstep 31push 44plant 54-high 67land 78back')
vehicle('vehicle_assembling_table','step',1,-2,1,
    '10look 20walk 32-walk 44check 58brace 68settle 79aim',
    '9aim 18turn 32push 45back 59-walk 72walk 85look')
vehicle('bradley','bradley_door',-1,-3,6,
    '9look 16latch 24pull 31back 40walk 48-plant 56duck 64duckstep 72duck 78settle 87close 94shut',
    '6close 13turn 20duck 29duckstep 36duck 42-plant 50walk 57land 65check 70latch 79pull 89back')
vehicle('lav_25','ramp',1,3,4,
    '8look 16latch 26back 34walk 41-walk 49plant 56duckstep 63duck 70duckstep 78settle 87close 95shut',
    '8turn 16duck 24duckstep 31duck 39duckstep 46walk 56-walk 62land 70latch 81pull 90check')
vehicle('lav_ad','ramp',-1,1,6,
    '7check 16latch 25-back 35walk 43-plant 50high 56duck 63duckstep 69duck 77settle 85close 94shut',
    '7turn 16push 23duckstep 30duck 36duckstep 43-plant 50back 57land 64check 71latch 80pull 91look')
vehicle('bmp_2','t90_hatch hatch',-1,1,3,
    '8post 15plant 23-high 32sill 40push 47walk 54-walk 61latch 67brace 73across 79straddle 85settle 91roof 96catch',
    '6catch 14roof 21push 29straddle 36-across 41post 49pull 57back 64walk 71-plant 77high 84plant 91land')
vehicle('lav_150','t90_hatch hatch',1,3,0,
    '9bar 16plant 25-high 34push 43walk 51check 60latch 66pull 72-across 79duck 84settle 91close 96shut',
    '6close 15turn 22brace 29sill 37across 43latch 50pull 58check 65back 72high 81-plant 89land')
vehicle('m_1a_2','t90_hatch hatch',1,5,2,
    '6bar 14plant 21-rung 29high 37push 43walk 50-walk 57check 62latch 68post 73sill 78straddle 84settle 90roof 95catch',
    '6shut 14roof 16turn 23push 30-across 36brace 42post 49pull 57walk 63-walk 69sill 76high 83-plant 90land 95back')
vehicle('t_90a','t90_hatch hatch',-1,2,4,
    '7look 14plant 20-high 28sill 35push 41walk 49-walk 56brace 62latch 67pull 73across 80duck 85settle 91roof 96catch',
    '5catch 14roof 21push 29sill 36straddle 41post 49pull 56check 62walk 69-back 75high 82-plant 90land')
vehicle('ztz_99a','t90_hatch hatch',1,7,1,
    '7post 14plant 22-high 30push 37sill 42walk 49-walk 56walk 62latch 68pull 74-across 79straddle 84settle 91roof 96shut',
    '6catch 13roof 19turn 25push 31sill 37brace 42post 50pull 57check 64-walk 71sill 77-plant 84plant 90land')
vehicle('yx_100','t90_hatch hatch',-1,5,5,
    '8bar 14plant 21-rung 28rung 34-high 41push 49walk 55-walk 62latch 68sill 74across 79duck 85settle 92catch 96shut',
    '7catch 15roof 21brace 29push 36-across 42latch 50pull 57check 64walk 70sill 76rung 83-rung 91land')
vehicle('plz_05','hatch t90_hatch',1,4,0,
    '7post 15plant 22-high 31push 38walk 46latch 52pull 59brace 67-across 74straddle 80settle 88roof 95catch',
    '5shut 14roof 22push 29sill 35-across 42latch 49pull 57back 64-plant 73rung 82-plant 90land')
vehicle('prism_tank','hatch',-1,3,2,
    '8look 17post 24plant 32-high 40brace 48latch 55pull 63-across 71duck 80settle 90roof 96shut',
    '7catch 16turn 24push 33across 41post 50pull 59check 67back 75plant 83-high 91land')
vehicle('fh_77bw','fh77_left fh77_right hatch step ladder',1,6,1,
    '7bar 17rung 25-rung 32rung 41-high 48latch 56pull 62post 69plant 75duck 82settle 89close 96shut',
    '5close 13turn 21duck 29across 35brace 42latch 50pull 58bar 65-rung 71rung 77-rung 84plant 92land')
vehicle('truck','cab_left cab_right step cab ladder',1,4,3,
    '8check 17latch 26pull 35back 44post 53plant 61-high 68duckstep 75duck 82settle 88close 96shut',
    '4shut 12close 16turn 25duck 33plant 42-high 49land 58check 67latch 76pull 85back')
vehicle('sodayo_pick_up','pickup_left pickup_right step cab ladder',1,1,1,
    '8look 17latch 26pull 36back 45post 53plant 61-across 68duck 75straddle 82settle 88close 96shut',
    '5shut 12close 16turn 24duck 33across 42plant 49land 55check 64latch 74pull 84back 93look')
vehicle('sodayo_pick_up_hmg','pickup_left pickup_right step cab ladder',-1,3,4,
    '9check 17latch 27pull 35back 43bar 54plant 60high 68duck 75brace 82settle 88close 95shut',
    '6close 14turn 23duck 31-across 37brace 43plant 49land 56look 64latch 73pull 82back 91check')
vehicle('sodayo_pick_up_rocket','pickup_left pickup_right step cab ladder',1,-2,5,
    '8look 17latch 29pull 38back 47post 54plant 62duckstep 69duck 75-across 82settle 87close 95shut',
    '4shut 11close 17turn 23duck 30brace 36-plant 45land 52back 59check 65latch 76pull 87look')
vehicle('sodayo_pick_up_tow','pickup_left pickup_right step cab ladder',-1,2,2,
    '7check 17latch 26pull 34back 43post 54plant 62-high 68duckstep 76duck 81settle 87close 96shut',
    '5close 13turn 20brace 28duck 34-across 42plant 48land 56back 64latch 75pull 84look')
vehicle('annihilator','ladder deck',1,8,5,
    '9bar 18rung 25-rung 32rung 39-rung 46rung 54-rung 62high 69sill 76push 83aim',
    '8turn 17brace 26high 33rung 41-rung 49rung 57-rung 65rung 73-rung 82plant 91land')
vehicle('bl_132','ladder deck',-1,5,3,
    '9look 18post 25plant 32-high 40rung 48-rung 56rung 65sill 72duck 80settle 85aim',
    '8aim 16turn 24push 32sill 41plant 49-rung 57rung 66-rung 74rung 82-plant 91land')
vehicle('mk_42','ladder deck',1,3,2,
    '9post 17plant 24-rung 32rung 41-rung 50rung 59high 66brace 73duckstep 82aim',
    '8turn 16duck 25brace 32back 41high 49-rung 57rung 65-rung 74rung 82plant 91land')
vehicle('mle_1934','ladder deck',-1,7,4,
    '8post 16rung 24-rung 32rung 40-rung 48rung 56-high 64sill 73balance 80brace 85aim',
    '9turn 17brace 26balance 33plant 40-rung 48rung 56-rung 65rung 73-rung 82plant 90land')

# Limitless Vehicles. Contact times below correspond to AccessCourse.
vehicle('lv/j10c','cockpit',1,4,2,
    '4bar 9rung 14-rung 19rung 24-rung 29rung 34-rung 39rung 44-rung 49rung 54-high 59sill 65brace 70across 75straddle 81duck 87settle 90roof 94catch 97shut',
    '5catch 12roof 16turn 22push 28straddle 33-across 38sill 44brace 48post 52plant 56-rung 60rung 64-rung 68rung 72-rung 76rung 80-rung 84rung 88-plant 93land')
vehicle('lv/j36','cockpit',-1,8,5,
    '4bar 8rung 12-rung 16rung 20-rung 24rung 28-rung 32rung 36-rung 40rung 44-rung 48rung 53-high 58push 63walk 68sill 74across 80duck 87settle 91roof 96shut',
    '6catch 14roof 18turn 23push 28sill 34-across 40walk 45post 49rung 53-rung 57rung 61-rung 65rung 69-rung 73rung 77-rung 81rung 85-rung 89plant 94land')
vehicle('lv/rafale','cockpit',1,5,3,
    '5post 9plant 13-rung 17rung 22-rung 26rung 30-rung 34rung 38-rung 43rung 47-rung 51rung 56-high 61push 66sill 71-across 77straddle 84duck 88settle 93catch 97shut',
    '7close 14roof 20turn 26push 31across 36brace 41sill 46post 50rung 54-rung 58rung 62-rung 66rung 70-rung 74rung 78-rung 82rung 86-plant 91land')
vehicle('lv/ah64d','mi28_door',-1,6,3,
    '8post 16plant 24-high 31rung 38-high 44sill 50check 57latch 64-across 71duck 78straddle 86settle 90close 96shut',
    '6close 14turn 21duck 29across 36sill 43latch 51pull 58bar 66rung 73-high 81plant 91land')
vehicle('lv/ah_6','mi28_door',1,0,1,
    '8look 15post 24plant 32-high 40push 48brace 57-across 65duck 72duckstep 80settle 88belt 95aim',
    '9turn 16brace 25duckstep 32duck 40across 48sill 56post 64plant 73-high 82-plant 91land')
vehicle('lv/z10','mi28_door',1,2,4,
    '8check 16post 24plant 31-rung 39high 47sill 54latch 61pull 67across 73duck 81settle 90close 96shut',
    '6shut 13close 20turn 28duck 35across 42sill 50latch 58pull 65high 73-plant 81plant 91land')
vehicle('lv/ztl11','t90_hatch hatch',1,5,2,
    '7bar 15plant 22-rung 29high 37push 44walk 50-walk 58latch 64pull 70sill 75-across 81duck 87settle 92roof 97shut',
    '6catch 14roof 21push 29sill 34across 42latch 49pull 55walk 62-walk 69sill 76-rung 84plant 92land')
vehicle('lv/ztz99a','t90_hatch hatch',-1,3,3,
    '7post 14plant 21-high 28sill 35push 43walk 51-walk 57latch 63pull 69across 74straddle 81duck 88settle 93catch 97shut',
    '6catch 13roof 20turn 27push 32-across 40latch 47pull 54check 61walk 68-walk 74high 81-plant 87plant 93land')
vehicle('lv/lav150','t90_hatch hatch',1,1,1,
    '8bar 17plant 24-high 31sill 42push 50walk 57check 62latch 68pull 74across 80duck 87settle 93close 97shut',
    '6shut 13close 21push 29-across 37sill 45latch 52pull 60check 68back 77high 84-plant 92land')
vehicle('lv/lav_ad','t90_hatch hatch',-1,7,3,
    '8look 15bar 21plant 27-rung 33rung 39-high 46sill 54push 61latch 67brace 74across 82duck 88settle 92roof 96shut',
    '7catch 15roof 22push 29-across 36brace 43post 50pull 56check 62high 68rung 75-rung 82plant 92land')
vehicle('lv/m1a2','t90_hatch hatch',-1,4,2,
    '7bar 14plant 20-high 27rung 34sill 41push 48walk 55-walk 61latch 67pull 73across 80straddle 87settle 92roof 97shut',
    '6catch 14roof 21push 28across 34sill 41latch 49pull 56check 63walk 70sill 77-high 85plant 92land')
vehicle('lv/dump_truck','cab',1,8,4,
    '8latch 16pull 24post 32plant 42-rung 53high 62duckstep 70duck 79settle 86close 94shut',
    '8close 16turn 25duck 34sill 44high 54-rung 64plant 73-plant 82land 90latch 96pull')
vehicle('lv/hiace','cab',1,-1,5,
    '9latch 18pull 25back 34post 44plant 54-across 65duck 74brace 80settle 86close 94shut',
    '7close 16turn 24duck 32across 43brace 53plant 64-back 76land 84check 91latch 96pull')
vehicle('lv/htf5980','cab',-1,5,3,
    '7latch 16pull 24post 34plant 43-high 51sill 61duckstep 70duck 80settle 86close 95shut',
    '6shut 14close 22turn 31duckstep 39duck 50plant 61-high 71plant 81land 89latch 95pull')
vehicle('lv/cssa5','cab',1,1,2,
    '9latch 18pull 26back 35post 47plant 57-high 65across 71duck 79settle 86close 93shut',
    '8close 16turn 26duck 36across 46sill 57-plant 68back 77land 86latch 94pull')
vehicle('lv/atv_coyoto','cab',1,2,3,
    '11look 19bar 28plant 40high 51-across 62saddle 74brace 82settle',
    '9turn 17brace 26saddle 36across 48high 58plant 69-rail 80land 90back')
vehicle('lv/atv_mrzr4','cab',-1,4,1,
    '12check 19post 27plant 36high 46sill 56across 64duck 73brace 81settle',
    '8turn 16brace 25duck 37-across 46sill 56plant 67balance 78land 88check')
vehicle('lv/motorcycle','cab',1,-4,1,
    '10look 23grip 33plant 42swing 54-swing 63saddle 71saddle 81saddle',
    '10saddle 20grip 32saddle 45-swing 58swing 69plant 80back 91check')
vehicle('lv/bgm_71_tow','step',-1,-3,6,
    '12look 24walk 35-plant 46brace 57duck 68settle 78aim',
    '10aim 21turn 33brace 45push 58-plant 70back 83check')
vehicle('lv/assault_boat','deck',1,-3,3,
    '9look 18latch 29rail 39balance 46-rail 55across 64duckstep 76settle',
    '9turn 17push 27balance 37rail 48-balance 59rail 68back 79land 89check')


def solve(token, side, arm, lean):
    mirrored = token.startswith('-') ^ (side < 0)
    (pitch, twist, gaze, hip, nod, roll, load), a, b, c, d = keys[token.lstrip('-')]
    if token.lstrip('-') not in {'still','seated'}:
        pitch += lean
        a = (a[0]-arm, a[1], a[2])
    if mirrored:
        a, b, c, d = b, a, d, c
        twist, gaze, roll, load = -twist, -gaze, -roll, -load
    return (pitch, twist, gaze, hip, nod, roll, load, *a, *b, *c, *d)


def breakdowns(rows, side):
    # Exact contacts are preserved. Each intermediate pose is reconstructed
    # from a staggered body score, never by interpolating detached pivots.
    times = sorted(rows)
    last = len(times)-1
    def slope(i, j):
        if i <= 0 or i >= last:
            return 0.
        a, b, c = times[i-1:i+2]
        m = (rows[b][j]-rows[a][j])/(b-a)
        n = (rows[c][j]-rows[b][j])/(c-b)
        return 0. if m*n <= 0 else 2*m*n/(m+n)
    def sample(i, j, f):
        a, b = times[i:i+2]
        pre = (.01, .06, .16, .085, .105, -.035, .14,
               side*.07, side*.04-.062, -.05, -side*.07, -side*.04-.062, -.05,
               .04, -.063, .01, .04, -.063, .01)[j]
        u = f+pre*16*f*f*(1-f)*(1-f)
        return mix(rows[a][j],rows[b][j],smooth(u)) + (b-a)*u*(1-u)*(
            (1-u)*slope(i,j)-u*slope(i+1,j))
    def frame(v):
        return pose(*v[:7], v[7:10], v[10:13], v[13:16], v[16:19])
    result = {t:frame(rows[t]) for t in times}
    for i, t in enumerate(times[:-1]):
        span = times[i+1]-t
        count = max(3, min(7, round(span*42)))
        for sub in range(1,count):
            u = sub/count
            result[t+span*u] = frame([sample(i,j,u) for j in range(19)])
    return result


def bake():
    import re
    base = {}
    for name in ('boarding', 'boarding_cab_door', 'dismount'):
        doc = read(name)
        for key, clip in doc['animations'].items():
            base[key] = (clip, doc[INTERACTIONS][key])
    out = {'format_version':'1.8.0', 'animations':{}, INTERACTIONS:{}}
    index = []
    for model, (variants, hand, wrist, lean, board, leave) in scores.items():
        vehicle_id = model.replace('lv/', 'ywzj_vehicle:') if '/' in model else 'superbwarfare:'+model
        for variant in variants:
            side = -1 if variant.endswith('_right') else 1 if variant.endswith('_left') else hand
            for action, line in [('boarding',board), ('dismount',leave)]:
                key = 'animation.'+action+'.'+variant
                anim, interaction = deepcopy(base[key])
                enter = action == 'boarding'
                start, finish = ('still','seated') if enter else ('seated','still')
                rows = {0: solve(start, side, wrist, lean)}
                # Deck alternatives operate close to the ground. Do not
                # cycle a ladder beneath a rider already at deck level.
                if variant=='deck' and len(variants)>1:
                    line = '12look 25rail 39balance 53-rail 64walk 76settle' if enter else '10turn 21push 34rail 49balance 63-rail 78land 89back'
                if variant in ('cab','step','ladder') and len(variants)>1 and any('_left' in v for v in variants):
                    line = '10check 22post 34plant 44-high 54push 64across 75brace 82aim' if enter else '10turn 19brace 33across 44sill 56high 66-plant 77land 88back'
                for event in line.split():
                    pct, label = re.fullmatch(r'(\d+)(-?[a-z]+)', event).groups()
                    u = int(pct)/100
                    assert max(rows) < u < 1, (model,event)
                    rows[u] = solve(label,side,wrist,lean)
                rows[1] = solve(finish,side,wrist,lean)
                rider = interaction['participants'][0]
                rider['bones'] = track(breakdowns(rows, side), anim['animation_length'])
                full = key+'.'+vehicle_id.replace(':','_')
                out['animations'][full] = anim
                out[INTERACTIONS][full] = interaction
                index.append(full)
    assert len(index) == len(set(index))
    assert len(scores) == 58
    write('fleet', out)
    (ASSETS/'fleet.txt').write_text('\n'.join(sorted(index))+'\n', encoding='utf8')
    print(len(scores), 'vehicles,', len(index), 'named clips')


if __name__ == '__main__':
    approach()
    bake()
