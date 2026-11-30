import bpy, json, math, os
from mathutils import Vector

src = os.environ.get("EMMA_GLB", "app/src/main/assets/english_omega_pwa/emma-assets/emma-base-rigged.glb")
out_dir = os.environ.get("EMMA_OUT", "docs/emma-assets")
os.makedirs(out_dir, exist_ok=True)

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
mouth_z = lo.z + face_height * 0.36
eye_z = lo.z + face_height * 0.69
brow_z = lo.z + face_height * 0.79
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
    return gauss(p.x, p.z, cx+side*sx*.22, eye_z, sx*.16, sz*.055)
def brow_mask(p, side):
    return gauss(p.x, p.z, cx+side*sx*.22, brow_z, sx*.16, sz*.035)

def open_mouth(p, hw, fw):
    m=mouth_mask(p)*hw*fw
    upper=gauss(p.x,p.z,cx,mouth_z+sz*.035,sx*.22,sz*.04)
    lower=gauss(p.x,p.z,cx,mouth_z-sz*.035,sx*.22,sz*.04)
    return (0,-sz*.012*m, sz*.030*lower*m-sz*.022*upper*m)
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
for n in ["viseme_sil","viseme_PP"]: add_shape(n, close_mouth)
for n in ["viseme_FF","viseme_TH"]: add_shape(n, lambda p,h,f:(0,0,sz*.008*mouth_mask(p)*h*f))
for n in ["viseme_DD","viseme_nn","viseme_SS","viseme_CH","viseme_kk","viseme_RR"]: add_shape(n, lambda p,h,f:(0,-sz*.004*mouth_mask(p)*h*f,0))
for n in ["viseme_aa"]: add_shape(n, open_mouth)
for n in ["viseme_E","viseme_I"]: add_shape(n, smile(1))
for n in ["viseme_O","viseme_U"]: add_shape(n, round_lips)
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

# Export a separate candidate; never overwrite the generic production fallback.
candidate=os.path.join(out_dir,"emma-facial-rig-candidate.glb")
bpy.ops.object.select_all(action="SELECT")
bpy.ops.export_scene.gltf(filepath=candidate, export_format="GLB", use_selection=False, export_image_format="JPEG", export_jpeg_quality=90)
report={
 "status":"prototype_only_not_reference_matched",
 "source":src,
 "candidate":candidate,
 "mesh":mesh.name,
 "head_vertex_count":len(head_ids),
 "head_bounds_min":list(lo),
 "head_bounds_max":list(hi),
 "shape_key_count":len(names),\n "jaw_open_present":"jawOpen" in names,\n "candidate_bytes":os.path.getsize(candidate),
 "shape_keys":names,
 "limitations":[
  "Deformations are procedural test controls on the generic base topology.",
  "They are not a sculpted Emma likeness and are not approved for production display.",
  "Eye closure, lip contact, and viseme quality require visual review and on-device testing."
 ]
}
with open(os.path.join(out_dir,"emma-facial-rig-candidate.json"),"w",encoding="utf-8") as f:
 json.dump(report,f,indent=2)
print(json.dumps(report,indent=2))
