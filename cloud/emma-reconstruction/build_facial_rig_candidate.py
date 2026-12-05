import bpy, json, math, os
from mathutils import Vector

src = os.environ.get("EMMA_GLB", "app/src/main/assets/english_omega_pwa/emma-assets/emma-base-rigged.glb")
out_dir = os.environ.get("EMMA_OUT", "docs/emma-assets")
os.makedirs(out_dir, exist_ok=True)
reference_path = os.path.join(os.path.dirname(__file__), "emma-reference-landmarks.json")
with open(reference_path, encoding="utf-8") as reference_file:
    reference_landmarks = json.load(reference_file)
front_reference = reference_landmarks["front"]
reference_top_y = float(front_reference["hair_part"][1])
reference_chin_y = float(front_reference["chin"][1])
reference_vertical_span = reference_chin_y - reference_top_y
if reference_vertical_span <= 0:
    raise RuntimeError("Invalid Emma reference vertical landmarks")
def reference_z_fraction(point_name):
    y = float(front_reference[point_name][1])
    return max(0.0, min(1.0, (reference_chin_y - y) / reference_vertical_span))
eye_reference_y = (float(front_reference["left_eye_center"][1]) + float(front_reference["right_eye_center"][1])) * .5
eye_z_fraction = (reference_chin_y - eye_reference_y) / reference_vertical_span
eye_spacing_px = abs(float(front_reference["right_eye_center"][0]) - float(front_reference["left_eye_center"][0]))
face_outline_x = [float(p[0]) for p in front_reference["face_outline"]]
eye_spacing_fraction = eye_spacing_px / (max(face_outline_x) - min(face_outline_x))

bpy.ops.object.select_all(action="SELECT")
bpy.ops.object.delete(use_global=False)
bpy.ops.import_scene.gltf(filepath=src)

mesh = bpy.data.objects.get("char1")
if not mesh or mesh.type != "MESH":
    raise RuntimeError("Expected imported skinned mesh 'char1' was not found")
head_group = mesh.vertex_groups.get("Head")
if not head_group:
    raise RuntimeError("Head vertex group is required; refusing to guess facial vertices")

# Establish a head-local coordinate frame from vertices strongly weighted to Head.
head_ids = set()
for v in mesh.data.vertices:
    if any(g.group == head_group.index and g.weight >= 0.35 for g in v.groups):
        head_ids.add(v.index)
if len(head_ids) < 1000:
    raise RuntimeError(f"Insufficient Head vertices: {len(head_ids)}")
coords = [mesh.data.vertices[i].co.copy() for i in head_ids]
lo = Vector(tuple(min(p[k] for p in coords) for k in range(3)))
hi = Vector(tuple(max(p[k] for p in coords) for k in range(3)))
span = hi - lo
if min(span) <= 1e-5:
    raise RuntimeError("Degenerate head bounds")

# This is a conservative deformation prototype, not a likeness sculpt.
# Imported base uses X horizontal, Y depth (front is -Y), Z vertical.
cx = (lo.x + hi.x) * 0.5
front_y = lo.y
face_width = span.x
face_height = span.z
mouth_z = lo.z + face_height * reference_z_fraction("mouth_center")
eye_z = lo.z + face_height * eye_z_fraction
brow_z = lo.z + face_height * ((reference_z_fraction("left_brow_center") + reference_z_fraction("right_brow_center")) * .5)
eye_dx_fraction = eye_spacing_fraction * .5
depth_gate = max(span.y * 0.42, 0.025)

def gauss(x, z, px, pz, sx, sz):
    return math.exp(-0.5 * (((x-px)/sx)**2 + ((z-pz)/sz)**2))

def head_weight(v):
    try:
        return mesh.vertex_groups["Head"].weight(v.index)
    except RuntimeError:
        return 0.0

def front_weight(v):
    # Limit deformations to the visible facial surface, avoiding skull rear/hair.
    d = max(0.0, min(1.0, 1.0 - (v.co.y-front_y)/depth_gate))
    return d*d

# Blender treats the first shape_key_add call as the reference Basis.
# Create it explicitly so jawOpen is exported as a real morph target.
if mesh.data.shape_keys is None:
    mesh.shape_key_add(name="Basis", from_mix=False)

def add_shape(name, displacement):
    key = mesh.shape_key_add(name=name, from_mix=False)
    for v in mesh.data.vertices:
        hw = head_weight(v)
        if hw < 0.12:
            continue
        fw = front_weight(v)
        if fw < 0.02:
            continue
        dx, dy, dz = displacement(v.co, hw, fw)
        key.data[v.index].co = v.co + Vector((dx, dy, dz))
    return key

sx = face_width
sz = face_height
# All amplitudes scale with the measured head dimensions.
def mouth_mask(p):
    return gauss(p.x, p.z, cx, mouth_z, sx*.24, sz*.075)
def eye_mask(p, side):
    return gauss(p.x, p.z, cx+side*sx*eye_dx_fraction, eye_z, sx*.16, sz*.055)
def brow_mask(p, side):
    return gauss(p.x, p.z, cx+side*sx*eye_dx_fraction, brow_z, sx*.16, sz*.035)

def open_mouth(p, hw, fw):
    m=mouth_mask(p)*hw*fw
    upper=gauss(p.x,p.z,cx,mouth_z+sz*.035,sx*.22,sz*.04)
    lower=gauss(p.x,p.z,cx,mouth_z-sz*.035,sx*.22,sz*.04)
    return (0,-sz*.018*m, sz*.075*lower*m-sz*.040*upper*m)
def close_mouth(p, hw, fw):
    m=mouth_mask(p)*hw*fw
    return (0,-sz*.004*m,0)
def round_lips(p, hw, fw):
    m=mouth_mask(p)*hw*fw
    return (0,-sz*.012*m,0)
def smile(side):
    def fn(p,hw,fw):
        m=mouth_mask(p)*hw*fw
        corner=gauss(p.x,p.z,cx+side*sx*.23,mouth_z,sx*.08,sz*.06)
        return (side*sx*.012*m, -sz*.003*m, sz*.018*corner*m)
    return fn
def blink(side, amount):
    def fn(p,hw,fw):
        m=eye_mask(p,side)*hw*fw
        return (0,0,-sz*.035*amount*m)
    return fn
def brow(side, amount):
    def fn(p,hw,fw):
        m=brow_mask(p,side)*hw*fw
        return (0,0,sz*.018*amount*m)
    return fn

add_shape("jawOpen", open_mouth)
add_shape("jawForward", lambda p,h,f:(0,-sz*.008*mouth_mask(p)*h*f,0))
add_shape("jawLeft", lambda p,h,f:(sx*.008*mouth_mask(p)*h*f,0,0))
add_shape("jawRight", lambda p,h,f:(-sx*.008*mouth_mask(p)*h*f,0,0))
add_shape("mouthClose", close_mouth)
add_shape("mouthFunnel", round_lips)
add_shape("mouthPucker", round_lips)
add_shape("mouthSmileLeft", smile(-1))
add_shape("mouthSmileRight", smile(1))
add_shape("mouthFrownLeft", lambda p,h,f:(smile(-1)(p,h,f)[0],0,-smile(-1)(p,h,f)[2]))
add_shape("mouthFrownRight", lambda p,h,f:(smile(1)(p,h,f)[0],0,-smile(1)(p,h,f)[2]))
add_shape("mouthStretchLeft", smile(-1))
add_shape("mouthStretchRight", smile(1))
add_shape("upperLipRaise", lambda p,h,f:(0,0,sz*.012*gauss(p.x,p.z,cx,mouth_z+sz*.035,sx*.22,sz*.04)*h*f))
add_shape("lowerLipDepress", lambda p,h,f:(0,0,-sz*.012*gauss(p.x,p.z,cx,mouth_z-sz*.035,sx*.22,sz*.04)*h*f))
add_shape("lipPress", close_mouth)
# Give each viseme a distinct geometric signature. The earlier prototype
# reused identical callbacks for several phonemes, which created nominally
# different keys with indistinguishable mouth poses.
def viseme_ff(p, hw, fw):
    m=mouth_mask(p)*hw*fw
    upper=gauss(p.x,p.z,cx,mouth_z+sz*.028,sx*.20,sz*.035)
    lower=gauss(p.x,p.z,cx,mouth_z-sz*.030,sx*.20,sz*.035)
    return (0,-sz*.010*m,sz*.018*upper*m-sz*.006*lower*m)
def viseme_th(p, hw, fw):
    m=mouth_mask(p)*hw*fw
    center=gauss(p.x,p.z,cx,mouth_z,sx*.10,sz*.035)
    return (0,-sz*.014*m,sz*.012*center*m)
def viseme_dd(p, hw, fw):
    m=mouth_mask(p)*hw*fw
    upper=gauss(p.x,p.z,cx,mouth_z+sz*.018,sx*.18,sz*.028)
    lower=gauss(p.x,p.z,cx,mouth_z-sz*.018,sx*.18,sz*.028)
    return (0,-sz*.006*m,sz*.010*(lower-upper)*m)
def viseme_narrow(p, hw, fw, amount):
    m=mouth_mask(p)*hw*fw
    side=gauss(p.x,p.z,cx,mouth_z,sx*.24,sz*.05)
    return (-math.copysign(sx*.010*amount*(p.x-cx),p.x-cx)*m,
            -sz*.006*amount*m,0)
def viseme_round(p, hw, fw, amount):
    m=mouth_mask(p)*hw*fw
    radial=gauss(p.x,p.z,cx,mouth_z,sx*.20,sz*.06)
    return (0,-sz*.010*amount*radial*m,sz*.004*amount*radial*m)
def viseme_aa(p, hw, fw):
    dx,dy,dz=open_mouth(p,hw,fw)
    return (dx,dy*1.12,dz*1.18)
def viseme_e(p, hw, fw):
    dx,dy,dz=smile(1)(p,hw,fw)
    return (dx*1.12,dy,dz*.72)
def viseme_i(p, hw, fw):
    dx,dy,dz=smile(1)(p,hw,fw)
    return (dx*1.35,dy*1.15,dz*.48)
def viseme_o(p, hw, fw): return viseme_round(p,hw,fw,1.0)
def viseme_u(p, hw, fw): return viseme_round(p,hw,fw,1.45)
add_shape("viseme_sil", close_mouth)
add_shape("viseme_PP", lambda p,h,f:(0,-sz*.010*mouth_mask(p)*h*f,0))
add_shape("viseme_FF", viseme_ff)
add_shape("viseme_TH", viseme_th)
add_shape("viseme_DD", viseme_dd)
add_shape("viseme_nn", lambda p,h,f:(0,-sz*.003*mouth_mask(p)*h*f,sz*.003*mouth_mask(p)*h*f))
add_shape("viseme_SS", lambda p,h,f:viseme_narrow(p,h,f,.75))
add_shape("viseme_CH", lambda p,h,f:viseme_narrow(p,h,f,1.15))
add_shape("viseme_kk", lambda p,h,f:(0,-sz*.008*mouth_mask(p)*h*f,-sz*.006*mouth_mask(p)*h*f))
add_shape("viseme_RR", lambda p,h,f:(0,-sz*.005*mouth_mask(p)*h*f,sz*.006*mouth_mask(p)*h*f))
add_shape("viseme_aa", viseme_aa)
add_shape("viseme_E", viseme_e)
add_shape("viseme_I", viseme_i)
add_shape("viseme_O", viseme_o)
add_shape("viseme_U", viseme_u)
add_shape("eyeBlinkLeft", blink(-1,1))
add_shape("eyeBlinkRight", blink(1,1))
add_shape("eyeSquintLeft", blink(-1,.45))
add_shape("eyeSquintRight", blink(1,.45))
add_shape("eyeWideLeft", blink(-1,-.55))
add_shape("eyeWideRight", blink(1,-.55))
add_shape("browInnerUp", lambda p,h,f:(0,0,sz*.012*gauss(p.x,p.z,cx,brow_z,sx*.12,sz*.04)*h*f))
add_shape("browOuterUpLeft", brow(-1,1))
add_shape("browOuterUpRight", brow(1,1))
add_shape("browDownLeft", brow(-1,-1))
add_shape("browDownRight", brow(1,-1))

names=[k.name for k in mesh.data.shape_keys.key_blocks[1:]]
if len(names) < 35 or "jawOpen" not in names:
    raise RuntimeError(f"Expected at least 35 facial keys, got {len(names)}")

# Give the oral cavity the same semantic morph names as the face surface.
# This creates a visible dark mouth opening instead of relying on tiny skin-only motion.
cavity=bpy.data.objects.get("Emma_Mouth_Cavity")
# The first workflow pass inspects the untouched base model, before the
# permanent head-rebuild stage creates this dedicated oral-cavity mesh.
# Keep that pass compatible; the second pass (rebuilt head) must include it.
has_cavity=bool(cavity and cavity.type=="MESH")
if has_cavity and cavity.data.shape_keys is None:
    cavity.shape_key_add(name="Basis", from_mix=False)
cavity_morph_specs={
 "jawOpen":(1.0,1.0,14.0),
 "mouthOpen":(1.0,1.0,14.0),
 "mouthClose":(1.0,1.0,.04),
 "mouthFunnel":(.58,1.0,8.0),
 "mouthPucker":(.52,1.0,6.0),
 "viseme_PP":(1.0,1.0,.04),
 "viseme_FF":(.92,1.0,.65),
 "viseme_TH":(.96,1.0,2.0),
 "viseme_aa":(1.0,1.0,12.0),
 "viseme_E":(1.12,1.0,2.4),
 "viseme_I":(1.18,1.0,2.0),
 "viseme_O":(.56,1.0,8.0),
 "viseme_U":(.50,1.0,7.0)
}
cavity_morph_metrics={}
if has_cavity:
    for morph_name,(scale_x,scale_y,scale_z) in cavity_morph_specs.items():
        key=cavity.shape_key_add(name=morph_name,from_mix=False)
        moved=0; max_delta=0.0
        for i,vertex in enumerate(cavity.data.vertices):
            original=vertex.co
            target=Vector((original.x*scale_x,original.y*scale_y,original.z*scale_z))
            key.data[i].co=target
            delta=(target-original).length
            if delta>1e-8: moved+=1
            max_delta=max(max_delta,delta)
        if moved==0:
            raise RuntimeError("Zero-displacement mouth-cavity morph: "+morph_name)
        cavity_morph_metrics[morph_name]={"moved_vertices":moved,"max_delta":max_delta}

# Measure each morph target: a named key must actually deform the mesh.
def morph_metrics(key):
    moved=0
    max_delta=0.0
    sum_delta=0.0
    for i, point in enumerate(key.data):
        d=(point.co-mesh.data.vertices[i].co).length
        if d > 1e-8:
            moved += 1
            max_delta=max(max_delta,d)
            sum_delta += d
    return {"moved_vertices":moved,"max_delta":max_delta,"mean_delta_all_vertices":sum_delta/len(mesh.data.vertices)}

morph_report={k.name:morph_metrics(k) for k in mesh.data.shape_keys.key_blocks[1:]}
zero_morphs=[name for name,m in morph_report.items() if m["moved_vertices"] == 0]
if zero_morphs:
    raise RuntimeError("Zero-displacement facial morphs: "+", ".join(zero_morphs))

# Detect aliases: two differently named visemes must not export identical vertex
# poses. This catches the previous implementation where several phonemes shared
# the same callback and therefore produced no real articulation distinction.
viseme_names=["viseme_sil","viseme_PP","viseme_FF","viseme_TH","viseme_DD",
              "viseme_nn","viseme_SS","viseme_CH","viseme_kk","viseme_RR",
              "viseme_aa","viseme_E","viseme_I","viseme_O","viseme_U"]
viseme_distinctness={}
keys=mesh.data.shape_keys.key_blocks
for i,left_name in enumerate(viseme_names):
    left=keys.get(left_name)
    if left is None: raise RuntimeError("Missing viseme for distinctness audit: "+left_name)
    for right_name in viseme_names[i+1:]:
        right=keys.get(right_name)
        if right is None: raise RuntimeError("Missing viseme for distinctness audit: "+right_name)
        max_pose_delta=max((left.data[v].co-right.data[v].co).length
                           for v in range(len(mesh.data.vertices)))
        viseme_distinctness[left_name+"__"+right_name]=max_pose_delta
        if max_pose_delta<=1e-6:
            raise RuntimeError("Viseme alias detected: "+left_name+" and "+right_name)

# Export a separate candidate; never overwrite the generic production fallback.
candidate=os.path.join(out_dir,"emma-facial-rig-candidate.glb")
bpy.ops.object.select_all(action="SELECT")
bpy.ops.export_scene.gltf(filepath=candidate, export_format="GLB", use_selection=False, export_image_format="JPEG", export_jpeg_quality=90)
mesh_name = mesh.name

# Render actual candidate deformations for visual QA before they can be approved.
# Use the Head-weighted vertices to frame the face, with front facing -Y.
head_world = [mesh.matrix_world @ mesh.data.vertices[i].co for i in head_ids]
hmin = Vector([min(p[k] for p in head_world) for k in range(3)])
hmax = Vector([max(p[k] for p in head_world) for k in range(3)])
hcenter = (hmin + hmax) * 0.5
hsize = max(hmax[k] - hmin[k] for k in range(3))
scene = bpy.context.scene
scene.render.engine = "CYCLES"
scene.cycles.device = "CPU"
scene.cycles.samples = 12
scene.render.resolution_x = 640
scene.render.resolution_y = 640
scene.render.resolution_percentage = 100
scene.render.image_settings.file_format = "PNG"
scene.world.color = (0.055, 0.065, 0.085)
for light in [o for o in bpy.context.scene.objects if o.type == "LIGHT"]:
    bpy.data.objects.remove(light, do_unlink=True)
bpy.ops.object.light_add(type="AREA", location=(hcenter.x-2, hcenter.y-3, hcenter.z+2))
key_light = bpy.context.object
key_light.data.energy = 1100
key_light.data.size = 3
key_light.rotation_euler = (hcenter-key_light.location).to_track_quat("-Z","Y").to_euler()
bpy.ops.object.light_add(type="AREA", location=(hcenter.x+2, hcenter.y-1, hcenter.z+0.5))
fill_light = bpy.context.object
fill_light.data.energy = 550
fill_light.data.size = 2
fill_light.rotation_euler = (hcenter-fill_light.location).to_track_quat("-Z","Y").to_euler()
bpy.ops.object.camera_add(location=hcenter + Vector((0,-1,0.02))*max(hsize*3.4,1.0))
cam = bpy.context.object
cam.rotation_euler = (hcenter-cam.location).to_track_quat("-Z","Y").to_euler()
cam.data.type = "ORTHO"
cam.data.ortho_scale = max(hsize*1.35,0.5)
scene.camera = cam
for key in mesh.data.shape_keys.key_blocks:
    key.value = 0.0
if has_cavity:
    for key in cavity.data.shape_keys.key_blocks:
        key.value = 0.0
scene.render.filepath = os.path.join(out_dir,"emma-facial-neutral-preview.png")
bpy.ops.render.render(write_still=True)
mesh.data.shape_keys.key_blocks["jawOpen"].value = 1.0
if has_cavity:
    cavity.data.shape_keys.key_blocks["jawOpen"].value = 1.0
scene.render.filepath = os.path.join(out_dir,"emma-facial-jaw-open-preview.png")
bpy.ops.render.render(write_still=True)
mesh.data.shape_keys.key_blocks["jawOpen"].value = 0.0
if has_cavity:
    cavity.data.shape_keys.key_blocks["jawOpen"].value = 0.0
mesh.data.shape_keys.key_blocks["eyeBlinkLeft"].value = 1.0
mesh.data.shape_keys.key_blocks["eyeBlinkRight"].value = 1.0
scene.render.filepath = os.path.join(out_dir,"emma-facial-blink-preview.png")
bpy.ops.render.render(write_still=True)

# Render neutral orthographic views for silhouette and hair QA.
for key in mesh.data.shape_keys.key_blocks:
    key.value = 0.0
view_specs=[
 ("front",(0,-1,0.02)),
 ("three-quarter",(-0.72,-0.72,0.02)),
 ("profile",(-1,0,0.02)),
 ("rear",(0,1,0.02))
]
for view_name, direction in view_specs:
    direction=Vector(direction).normalized()
    cam.location=hcenter+direction*max(hsize*3.4,1.0)
    cam.rotation_euler=(hcenter-cam.location).to_track_quat("-Z","Y").to_euler()
    scene.render.filepath=os.path.join(out_dir,"emma-facial-view-"+view_name+".png")
    bpy.ops.render.render(write_still=True)
bpy.data.objects.remove(cam, do_unlink=True)

# Re-import the exported GLB and verify that morph targets survived glTF export.
bpy.ops.object.select_all(action="SELECT")
bpy.ops.object.delete(use_global=False)
bpy.ops.import_scene.gltf(filepath=candidate)
reimport_meshes = [o for o in bpy.context.scene.objects if o.type == "MESH" and o.data.shape_keys]
exported_keys = sorted({k.name for o in reimport_meshes for k in o.data.shape_keys.key_blocks[1:]})
missing = sorted(set(names) - set(exported_keys))
if missing:
    raise RuntimeError("Exported GLB lost shape keys: " + ", ".join(missing))
reimported_cavity=bpy.data.objects.get("Emma_Mouth_Cavity")
if has_cavity:
    if not reimported_cavity or not reimported_cavity.data.shape_keys:
        raise RuntimeError("GLB round-trip lost the animated mouth cavity")
    exported_cavity_keys=sorted(k.name for k in reimported_cavity.data.shape_keys.key_blocks[1:])
    missing_cavity_morphs=sorted(set(cavity_morph_specs)-set(exported_cavity_keys))
    if missing_cavity_morphs:
        raise RuntimeError("GLB round-trip lost mouth-cavity morphs: "+", ".join(missing_cavity_morphs))
else:
    exported_cavity_keys=[]
    missing_cavity_morphs=[]

# Verify that the re-imported facial mesh remains attached to the animated
# Head bone. Shape-key export alone is not evidence of a working facial rig.
reimported_char=bpy.data.objects.get(mesh_name)
reimported_armature=reimported_char.parent if reimported_char and reimported_char.parent and reimported_char.parent.type=="ARMATURE" else next((o for o in bpy.data.objects if o.type=="ARMATURE"),None)
if reimported_char is None or reimported_armature is None:
    raise RuntimeError("Facial rig round-trip lost the skinned character or its armature")
head_pose=reimported_armature.pose.bones.get("Head")
head_group_reimported=reimported_char.vertex_groups.get("Head")
armature_modifier=next((m for m in reimported_char.modifiers if m.type=="ARMATURE" and m.object==reimported_armature),None)
if head_pose is None or head_group_reimported is None or armature_modifier is None:
    raise RuntimeError("Facial mesh is missing Head bone weights or its Armature modifier")
probe_index=min(head_ids,key=lambda i:reimported_char.data.vertices[i].co.y)
depsgraph=bpy.context.evaluated_depsgraph_get()
def evaluated_head_probe():
    evaluated=reimported_char.evaluated_get(depsgraph)
    evaluated_mesh=evaluated.to_mesh()
    try:
        return evaluated.matrix_world @ evaluated_mesh.vertices[probe_index].co
    finally:
        evaluated.to_mesh_clear()
bpy.context.view_layer.update()
probe_rest=evaluated_head_probe()
saved_rotation_mode=head_pose.rotation_mode
saved_rotation=head_pose.rotation_euler.copy()
head_pose.rotation_mode="XYZ"
head_pose.rotation_euler.z=saved_rotation.z+0.16
bpy.context.view_layer.update()
probe_posed=evaluated_head_probe()
head_pose.rotation_euler=saved_rotation
head_pose.rotation_mode=saved_rotation_mode
bpy.context.view_layer.update()
head_motion=(probe_posed-probe_rest).length
if head_motion<=1e-5:
    raise RuntimeError("Animated Head bone produced no facial mesh deformation")
armature_attachment_validation={
    "passed":True,
    "roundtrip_passed":True,
    "armature":reimported_armature.name,
    "bone":"Head",
    "weighted_head_vertices":len(head_ids),
    "armature_modifier":armature_modifier.name,
    "pose_rotation_radians":0.16,
    "probe_vertex_index":probe_index,
    "probe_vertex_displacement_local":head_motion,
    "shape_keys_survived_roundtrip":len(missing)==0,
    "mouth_cavity_morphs_survived_roundtrip":len(missing_cavity_morphs)==0
}

report={
 "status":"prototype_only_not_reference_matched",
 "source":src,
 "candidate":candidate,
 "mesh":mesh_name,
 "head_vertex_count":len(head_ids),
 "head_bounds_min":list(lo),
 "head_bounds_max":list(hi),
 "shape_key_count":len(names),
 "mouth_cavity_morph_count":len(cavity_morph_specs) if has_cavity else 0,
 "mouth_cavity_morphs":sorted(cavity_morph_specs) if has_cavity else [],
 "mouth_cavity_morph_metrics":cavity_morph_metrics,
 "mouth_cavity_exported_morphs":exported_cavity_keys,
 "mouth_cavity_missing_morphs":missing_cavity_morphs,
 "mouth_cavity_export_validation":"passed" if has_cavity else "not_applicable_base_model",
 "jaw_open_present":"jawOpen" in names,
 "candidate_bytes":os.path.getsize(candidate),
 "shape_keys":names,
 "morph_metrics":morph_report,
 "viseme_distinctness_max_pose_delta":viseme_distinctness,
 "viseme_alias_count":sum(1 for delta in viseme_distinctness.values() if delta<=1e-6),
 "zero_displacement_morphs":zero_morphs,
 "four_view_previews":[
  "emma-facial-view-front.png",
  "emma-facial-view-three-quarter.png",
  "emma-facial-view-profile.png",
  "emma-facial-view-rear.png"
 ],
 "exported_shape_key_count":len(exported_keys),
 "export_validation":"passed",
 "missing_exported_shape_keys":missing,
 "armature_attachment_validation":armature_attachment_validation,
 "preview_files":[
  "emma-facial-neutral-preview.png",
  "emma-facial-jaw-open-preview.png",
  "emma-facial-blink-preview.png"
 ],
 "mouth_cavity_present":has_cavity,
 "limitations":[
  "Deformations are procedural test controls on the generic base topology.",
  "The oral cavity has dedicated open, close and viseme morphs; teeth/tongue detail and animated rig attachment still require review.",
  "The candidate is not approved for production display until reference likeness and on-device animation are verified.",
  "Eye closure, lip contact, and viseme quality require visual review and on-device testing."
 ]
}
with open(os.path.join(out_dir,"emma-facial-rig-candidate.json"),"w",encoding="utf-8") as f:
 json.dump(report,f,indent=2)
print(json.dumps(report,indent=2))
