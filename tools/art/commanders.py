"""
Renders the two commanders as figures for import_art.py. ccc-assets has them only as parts of 3D models without movements;
ccc-research-results has the parts put together. The movements are Astra's own.

    blender -b --factory-startup --python tools/art/commanders.py -- [folder that holds ccc-assets and ccc-research-results] [out] [only]

Writes <name>/<clip>_<direction>_<n>.png and <name>/place.json (how large the pictures are drawn, and which point of them the figure
stands on) to tools/art/commanders. The pictures are kept in the project, so that only a new look needs Blender. A list of beginnings
(ripley/walk_e,eradicator/idle) as the third argument renders only those: 132 pictures take a while, and several can run side by side.
"""
import json, math, os, sys
import bpy, numpy as np
from mathutils import Matrix, Vector

HERE = os.path.dirname(os.path.abspath(__file__))
ARGS = sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []
PACK = os.path.abspath(ARGS[0] if ARGS else os.path.join(HERE, '../../..'))
OUT = ARGS[1] if len(ARGS) > 1 else os.path.join(HERE, 'commanders')
ONLY = ARGS[2].split(',') if len(ARGS) > 2 else []
MODELS = os.path.join(PACK, 'ccc-research-results/research/CCC_COMMANDER_ASSEMBLY_PREVIEWS/')
TILE = 112 / 2 ** .5            # pixels for one tile along the ground
PITCH = math.asin(84 / 112)     # how far the camera looks down
FACING = {'ne': 45, 'e': 90, 'se': 135}  # 0 looks away from the viewer, 90 to the right
FINE = 2                        # rendered larger and made smaller again

turn = lambda axis, degrees: Matrix.Rotation(math.radians(degrees), 4, axis)
def about(point, rotation): return Matrix.Translation(point) @ rotation @ Matrix.Translation(-Vector(point))
def smooth(x, low, high):
    """0 below low, 1 above high, and softly from one to the other."""
    t = min(1, max(0, (x - low) / (high - low)))
    return t * t * (3 - 2 * t)
def wave(t, shift=0): return math.sin(2 * math.pi * (t + shift))
def between(t, *points):
    """Follows (time, value) points softly."""
    for (t0, a), (t1, b) in zip(points, points[1:]):
        if t <= t1: return a + (b - a) * smooth(t, t0, t1)
    return points[-1][1]


# ------------------------------------------------------------------ the figures: x to their left, y backwards, z up; bones are named, weights follow the place of a point

def ripley_weights(part, p):
    side = 'l' if p.x > 0 else 'r'
    x, z = abs(p.x), p.z
    if part.startswith(('shield', 'arm_armor_l')): return {'forearm_l': 1}
    if part.startswith(('ripley_arm_r', 'arm_armor_r')): return {'forearm_r': 1}
    if part.startswith('ripley_head'): return {'head': 1}
    if part.startswith('gloves'): return {'forearm_' + side: 1}
    if part.startswith(('Object036', 'shoulder_armor_r')): return {'upper_' + side: .6, 'chest': .4}
    if part.startswith('leg_armor'): return {'shin_' + side: 1}
    if part.startswith('feet'): return {'foot_' + side: 1}
    if part.startswith('cape'):
        low = smooth(20 - z, 3, 14)
        return {'cape': low, 'chest': 1 - low}
    if part.startswith(('belt', 'shirt')) and z < 13: return {'hips': 1}
    if part.startswith('body'):
        if x > 5.2 and z > 5 and (x > 6 or z > 11):  # an arm
            low = smooth(14.5 - z, 0, 2.4)
            up = smooth(x, 4.6, 6.2)
            return {'forearm_' + side: low * up, 'upper_' + side: (1 - low) * up, 'chest': 1 - up}
        if z < 11:
            leg = smooth(11 - z, 0, 2.5)
            low = smooth(7.6 - z, 0, 1.8)
            return {'shin_' + side: leg * low, 'thigh_' + side: leg * (1 - low), 'hips': 1 - leg}
    return {'chest': smooth(z, 12, 14.5), 'hips': 1 - smooth(z, 12, 14.5)}


def ripley_pose(clip, t):
    """A bone's matrix. The parents come first."""
    sway, lean, twist, up = 0, 4, 0, {'l': (6, -14), 'r': (4, -10)}  # arm: shoulder, elbow
    legs = {'l': (0, 0), 'r': (0, 0)}
    if clip == 'idle':
        lean, up = 3 + wave(t) * 1.2, {'l': (6 + wave(t) * 1.5, -14), 'r': (4 - wave(t) * 2, -10 - wave(t) * 2)}
        legs = {'l': (-5, 6), 'r': (6, 5)}
    elif clip == 'walk':
        for s, shift in (('l', 0), ('r', .5)):
            swing = wave(t, shift)
            legs[s] = (-26 * swing, 8 + 34 * max(0, wave(t, shift + .25)) ** 1.5)
        lean, twist, sway = 7, 7 * wave(t), 10 + 5 * wave(2 * t)
        up = {'l': (8 + 7 * wave(t), -16), 'r': (4 - 9 * wave(t), -14)}
    elif clip == 'attack':
        raised = between(t, (0, 0), (.4, 1), (.62, -.45), (1, 0))
        lean, twist = 4 - 9 * max(0, raised) + 18 * max(0, -raised), -20 * raised
        up = {'l': (8 + 10 * raised, -18), 'r': (4 - 95 * max(0, raised) - 30 * max(0, -raised), -10 - 55 * max(0, raised))}
        legs = {'l': (-16, 14), 'r': (18, 8)}
        sway = 8 * abs(raised)
    pose = {'hips': turn('Z', -twist * .3)}
    pose['chest'] = pose['hips'] @ about((0, 0, 12), turn('Z', twist) @ turn('X', lean))
    pose['head'] = pose['chest'] @ about((0, 0, 19.5), turn('Z', -twist * .8) @ turn('X', -lean * .8))
    pose['cape'] = pose['chest'] @ about((0, 3, 18.5), turn('X', -sway - lean * .6))
    for s, x in (('l', 1), ('r', -1)):
        shoulder, elbow = up[s]
        pose['upper_' + s] = pose['chest'] @ about((6 * x, 0, 18.3), turn('X', shoulder))
        pose['forearm_' + s] = pose['upper_' + s] @ about((7.4 * x, 0, 13.6), turn('X', elbow))
        hip, knee = legs[s]
        pose['thigh_' + s] = pose['hips'] @ about((2.7 * x, -.4, 10), turn('X', hip))
        pose['shin_' + s] = pose['thigh_' + s] @ about((2.8 * x, -.6, 6.7), turn('X', knee))
        pose['foot_' + s] = pose['shin_' + s] @ about((2.9 * x, -.2, 1.8), turn('X', -(hip + knee) * .75))
    return pose


def eradicator_weights(part, p):
    side = 'l' if p.x > 0 else 'r'
    for name in ('toe_front', 'toe_back', 'foot'):
        if part.startswith(name): return {'foot_' + side: 1}
    for name in ('leg_upper', 'leg_mid', 'leg_lower'):
        if part.startswith(name): return {name[4:] + '_' + side: 1}
    if part.startswith('pelvis'): return {'hips': 1}
    if part.startswith('flamethrower'): return {'arm_l': 1}
    if part.startswith(('railgun', 'Object')): return {'arm_r': 1}
    return {'chest': 1}


def eradicator_pose(clip, t):
    legs, twist, lean, arm, kick = {'l': (0, 0), 'r': (0, 0)}, 0, 0, {'l': 0, 'r': 0}, 0
    if clip == 'idle':
        lean, arm = wave(t) * 1.2, {'l': wave(t, .2) * 1.5, 'r': wave(t, .6) * 1.5}
    elif clip == 'walk':
        for s, shift in (('l', 0), ('r', .5)): legs[s] = (-20 * wave(t, shift), 26 * max(0, wave(t, shift + .25)) ** 1.3)
        twist, lean, arm = 5 * wave(t), 3 + 1.5 * wave(2 * t), {'l': 4 * wave(t), 'r': -4 * wave(t)}
    elif clip == 'attack':
        kick = between(t, (0, 0), (.25, 0), (.38, 1), (1, 0))
        lean, twist, arm = -7 * kick, 6 * kick, {'l': 0, 'r': -8 * kick}
    pose = {'hips': turn('Z', twist * .3)}
    pose['chest'] = pose['hips'] @ about((0, 3, 56), turn('Z', twist) @ turn('X', lean))
    pose['arm_l'] = pose['chest'] @ about((22, 0, 74), turn('X', arm['l']))
    pose['arm_r'] = pose['chest'] @ Matrix.Translation((0, 7 * kick, 0)) @ about((-22, 0, 74), turn('X', arm['r']))
    for s, x in (('l', 1), ('r', -1)):
        hip, bend = legs[s]
        pose['upper_' + s] = pose['hips'] @ about((21 * x, 1.5, 50), turn('X', hip - bend * .7))
        pose['mid_' + s] = pose['upper_' + s] @ about((21 * x, -10, 28.5), turn('X', bend * 1.5))
        pose['lower_' + s] = pose['mid_' + s] @ about((21 * x, 10, 19), turn('X', -bend * .8))
        pose['foot_' + s] = pose['lower_' + s] @ about((21 * x, -2, 6), turn('X', -hip))
    return pose


FIGURES = {  # model, height in tiles, pixels for a picture before it is cut, how each point follows the bones, movements, clips: pictures and pictures a second
    'ripley': ('ripley_skin_00_skinned.obj', 1.7, 180, ripley_weights, ripley_pose, dict(idle=(6, 5), walk=(8, 9), attack=(8, 10))),
    'eradicator': ('eradicator_skin_00_skinned.obj', 2.25, 240, eradicator_weights, eradicator_pose, dict(idle=(6, 5), walk=(8, 8), attack=(8, 11))),
}


def material(m):
    """The painted colour, a little brighter than it lies in the texture: the game is seen from far away, in daylight."""
    images = {('normal' if n.image.name.split('.')[0].split('_')[-2] == 'N' or '_N_' in n.image.name else 'colour'): n.image
              for n in m.node_tree.nodes if n.type == 'TEX_IMAGE' and n.image}
    nodes, links = m.node_tree.nodes, m.node_tree.links
    nodes.clear()
    out, shade, paint = nodes.new('ShaderNodeOutputMaterial'), nodes.new('ShaderNodeBsdfPrincipled'), nodes.new('ShaderNodeTexImage')
    bright = nodes.new('ShaderNodeGamma')
    paint.image = images['colour']
    bright.inputs['Gamma'].default_value = .62
    shade.inputs['Roughness'].default_value = .42
    shade.inputs['Metallic'].default_value = .25
    links.new(paint.outputs['Color'], bright.inputs['Color'])
    links.new(bright.outputs['Color'], shade.inputs['Base Color'])
    if 'normal' in images:
        rough, bump = nodes.new('ShaderNodeTexImage'), nodes.new('ShaderNodeNormalMap')
        rough.image = images['normal']
        rough.image.colorspace_settings.name = 'Non-Color'
        bump.inputs['Strength'].default_value = .7
        links.new(rough.outputs['Color'], bump.inputs['Color'])
        links.new(bump.outputs['Normal'], shade.inputs['Normal'])
    links.new(shade.outputs['BSDF'], out.inputs['Surface'])


def stage(box):
    scene = bpy.context.scene
    scene.render.engine = 'CYCLES'
    scene.cycles.samples, scene.cycles.use_denoising, scene.cycles.seed, scene.cycles.max_bounces = 28, False, 1, 3
    scene.render.threads_mode, scene.render.threads, scene.render.use_persistent_data = 'FIXED', 3, True
    scene.render.film_transparent = True
    scene.render.resolution_x = scene.render.resolution_y = box * FINE
    scene.render.image_settings.file_format, scene.render.image_settings.color_mode = 'PNG', 'RGBA'
    scene.view_settings.view_transform = 'Standard'
    world = bpy.data.worlds.new('sky')
    scene.world, world.use_nodes = world, True
    world.node_tree.nodes['Background'].inputs[0].default_value = (.86, .93, 1, 1)
    world.node_tree.nodes['Background'].inputs[1].default_value = 1.1
    sun = bpy.data.objects.new('sun', bpy.data.lights.new('sun', 'SUN'))
    sun.data.energy, sun.data.angle, sun.data.color = 4.2, .15, (1, .96, .88)
    sun.rotation_euler = Vector((.55, .5, -1)).to_track_quat('-Z', 'Y').to_euler()  # from the upper left, like the pack's
    scene.collection.objects.link(sun)
    camera = bpy.data.objects.new('camera', bpy.data.cameras.new('camera'))
    camera.data.type, camera.data.ortho_scale, camera.data.clip_end = 'ORTHO', box / TILE, 100
    look = Vector((0, math.cos(PITCH), -math.sin(PITCH)))
    middle = Vector((0, 0, .3 * box / TILE))
    camera.location, camera.rotation_euler = middle - look * 20, look.to_track_quat('-Z', 'Y').to_euler()
    scene.collection.objects.link(camera)
    scene.camera = camera
    return scene, box / 2, box / 2 - middle.z * math.cos(PITCH) * TILE  # where the figure's spot lies in the picture, from below


def render(name):
    model, height, box, weights, pose, clips = FIGURES[name]
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.wm.obj_import(filepath=MODELS + model, use_split_objects=True, use_split_groups=True)
    for m in bpy.data.materials: material(m)
    parts, tall = [], 0
    for o in [o for o in bpy.data.objects if o.type == 'MESH']:
        o.matrix_world = Matrix()
        points = [Vector((-v.co.x, v.co.y, v.co.z)) for v in o.data.vertices]  # Unity counts its axes the other way round: the model is a mirror image
        o.data.flip_normals()
        follow = [weights(o.name, p) for p in points]
        bones = sorted({b for w in follow for b in w})
        table = np.array([[w.get(b, 0) for b in bones] for w in follow])
        parts.append((o, np.array([(*p, 1) for p in points]), bones, table / table.sum(1, keepdims=True)))
        for f in o.data.polygons: f.use_smooth = True
        tall = max(tall, max(p.z for p in points))
    scene, x, y = stage(box)
    k = height / tall
    os.makedirs(os.path.join(OUT, name), exist_ok=True)
    for clip, (n, rate) in clips.items():
        for i in range(n):
            bones = pose(clip, i / n)
            at = [np.einsum('pb,bij,pj->pi', table, np.array([bones[b] for b in names]), points)[:, :3] for _, points, names, table in parts]
            low = min(a[:, 2].min() for a in at)  # whichever foot is lower stands on the ground
            for side, angle in FACING.items():
                file = f'{clip}_{side}_{i}'
                if ONLY and not any(f'{name}/{file}'.startswith(o) for o in ONLY): continue
                R = np.array(turn('Z', 180 - angle))[:3, :3]
                for (o, *_), a in zip(parts, at):
                    b = ((a - (0, 0, low)) @ R.T * k).astype(np.float32)
                    o.data.vertices.foreach_set('co', b.ravel())
                    o.data.update()
                scene.render.filepath = os.path.join(OUT, name, file + '.png')
                bpy.ops.render.render(write_still=True)
    return dict(x=x, y=round(y, 3), clips={c: dict(pictures=n, rate=r) for c, (n, r) in clips.items()})


if __name__ == '__main__':
    for name in FIGURES:
        if ONLY and not any(o.startswith(name) for o in ONLY): continue
        place = render(name)
        with open(os.path.join(OUT, name, 'place.json'), 'w') as h: json.dump(dict(fine=FINE, **place), h, indent=1)
