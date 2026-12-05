"""Create an isolated Emma facial-proportion sculpt candidate from the licensed base GLB.

This is deliberately a non-production candidate: it applies restrained, region-based
sculpt deltas to the existing head topology and exports four orthographic QA renders.
It does not claim pixel-accurate likeness without a registered multi-view reference.
"""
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

bpy.ops.object.select_all(action="SELECT")
bpy.ops.object.delete(use_global=False)
bpy.ops.import_scene.gltf(filepath=src)
mesh = bpy.data.objects.get("char1")
if not mesh or mesh.type != "MESH":
    raise RuntimeError("Expected skinned mesh 'char1' not found")
head = mesh.vertex_groups.get("Head")
if not head:
    raise RuntimeError("Head vertex group missing; cannot safely isolate facial geometry")

ids = [v.index for v in mesh.data.vertices
       if any(g.group == head.index and g.weight >= 0.35 for g in v.groups)]
if len(ids) < 1000:
    raise RuntimeError(f"Only {len(ids)} head vertices; aborting")

pts = [mesh.data.vertices[i].co.copy() for i in ids]
lo = Vector([min(p[k] for p in pts) for k in range(3)])
hi = Vector([max(p[k] for p in pts) for k in range(3)])
span = hi - lo
cx = (lo.x + hi.x) * .5
front = lo.y
W, H, D = span.x, span.z, span.y
if min(W, H, D) <= 1e-5:
    raise RuntimeError("Invalid head bounds")

# Front-facing coordinate convention was verified from the imported preview:
# X horizontal, Z vertical, and negative Y points toward the face.
def g2(x,z,px,pz,sx,sz):
    return math.exp(-.5 * (((x-px)/sx)**2 + ((z-pz)/sz)**2))

def weight(v):
    try:
        hw = head.weight(v.index)
    except RuntimeError:
        return 0.0
    # Smooth front-surface mask; suppress skull rear and hair.
    front_depth = max(0.0, min(1.0, 1.0 - (v.co.y-front)/(D*.40)))
    return hw * front_depth * front_depth

def add_sculpt_key(name, fn):
    key = mesh.shape_key_add(name=name, from_mix=False)
    moved = 0
    maximum = 0.0
    for v in mesh.data.vertices:
        w = weight(v)
        if w < .035:
            continue
        delta = Vector(fn(v.co)) * w
        if delta.length > 1e-8:
            key.data[v.index].co = v.co + delta
            moved += 1
            maximum = max(maximum, delta.length)
    if moved < 20:
        raise RuntimeError(f"{name} affected too few vertices ({moved})")
    return {"moved_vertices": moved, "max_delta": maximum}

if mesh.data.shape_keys is None:
    mesh.shape_key_add(name="Basis", from_mix=False)
basis = mesh.data.shape_keys.key_blocks[0]
if basis.name != "Basis":
    raise RuntimeError("Expected Basis shape key")

# Landmark positions are proportional to the measured head bounds. These are
# conservative shape refinements, not a substitute for landmark fitting to photos.
eye_z = lo.z + H*reference_z_fraction("left_eye_center")
brow_z = lo.z + H*((reference_z_fraction("left_brow_center")+reference_z_fraction("right_brow_center"))*.5)
cheek_z = lo.z + H*reference_z_fraction("cheek_center")
jaw_z = lo.z + H*reference_z_fraction("jaw_center")
nose_z = lo.z + H*reference_z_fraction("nose_bridge_midpoint")
mouth_z = lo.z + H*reference_z_fraction("mouth_center")
chin_z = lo.z

def oval_face(p):
    x,z=p.x,p.z
    lower = max(0.0,min(1.0,(lo.z+H*.62-z)/(H*.34)))
    jaw_region = g2(x,z,cx,jaw_z,W*.36,H*.22)
    # Gently taper lower jaw toward a soft oval chin.
    inward = (x-cx) * .045 * lower * jaw_region
    chin = g2(x,z,cx,chin_z,W*.22,H*.10)
    return (-inward, -H*.003*chin, 0.0)

def cheek_volume(p):
    x,z=p.x,p.z
    left=g2(x,z,cx-W*.22,cheek_z,W*.115,H*.105)
    right=g2(x,z,cx+W*.22,cheek_z,W*.115,H*.105)
    # A small forward shift rounds the cheek planes.
    return (0.0,-D*.018*(left+right),0.0)

def chin_refine(p):
    x,z=p.x,p.z
    chin=g2(x,z,cx,chin_z,W*.15,H*.085)
    return (0.0,-D*.012*chin, H*.004*chin)

def nose_bridge(p):
    x,z=p.x,p.z
    bridge=g2(x,z,cx,nose_z,W*.052,H*.19)
    tip=g2(x,z,cx,lo.z+H*.49,W*.075,H*.055)
    # Slightly increase forward projection at bridge and tip, with a narrower tip.
    return (0.0,-D*(.020*bridge+.026*tip),0.0)

def lip_definition(p):
    x,z=p.x,p.z
    upper=g2(x,z,cx,mouth_z+H*.018,W*.13,H*.026)
    lower=g2(x,z,cx,mouth_z-H*.018,W*.13,H*.026)
    return (0.0,-D*.009*(upper+lower),0.0)

metrics = {}
for name,fn in [
    ("emma_oval_jaw_refine",oval_face),
    ("emma_cheek_soft_volume",cheek_volume),
    ("emma_chin_refine",chin_refine),
    ("emma_nose_bridge_tip",nose_bridge),
    ("emma_lip_definition",lip_definition),
]:
    metrics[name]=add_sculpt_key(name,fn)

# Produce a combined neutral likeness candidate with all five sculpt keys active.
for k in mesh.data.shape_keys.key_blocks:
    k.value = 0.0
for name in metrics:
    mesh.data.shape_keys.key_blocks[name].value = 1.0

# Camera target and bounds include head-weighted vertices only.
world_pts=[mesh.matrix_world @ mesh.data.vertices[i].co for i in ids]
mn=Vector([min(p[k] for p in world_pts) for k in range(3)])
mx=Vector([max(p[k] for p in world_pts) for k in range(3)])
center=(mn+mx)*.5
size=max(mx[k]-mn[k] for k in range(3))
scene=bpy.context.scene
scene.render.engine="CYCLES"
scene.cycles.device="CPU"
scene.cycles.samples=16
scene.render.resolution_x=768
scene.render.resolution_y=768
scene.render.resolution_percentage=100
scene.render.image_settings.file_format="PNG"
scene.world.color=(.045,.05,.065)
for obj in [o for o in scene.objects if o.type=="LIGHT"]:
    bpy.data.objects.remove(obj,do_unlink=True)
for typ,loc,energy,area in [
    ("AREA",center+Vector((-2,-3,2)),1200,3.0),
    ("AREA",center+Vector((2,-2,.5)),650,2.0),
    ("AREA",center+Vector((0,2,1)),500,2.5)]:
    bpy.ops.object.light_add(type=typ,location=loc)
    light=bpy.context.object
    light.data.energy=energy
    light.data.shape="DISK"
    light.data.size=area
    light.rotation_euler=(center-light.location).to_track_quat("-Z","Y").to_euler()
bpy.ops.object.camera_add(location=center+Vector((0,-1,0))*max(size*3.2,1.0))
cam=bpy.context.object
cam.data.type="ORTHO"
cam.data.ortho_scale=max(size*1.35,.5)
scene.camera=cam

views=[
 ("front",(0,-1,0)),
 ("three-quarter",(-.707,-.707,0)),
 ("profile",(-1,0,0)),
 ("rear",(0,1,0)),
]
for name,direction in views:
    direction=Vector(direction).normalized()
    cam.location=center+direction*max(size*3.2,1.0)
    cam.rotation_euler=(center-cam.location).to_track_quat("-Z","Y").to_euler()
    scene.render.filepath=os.path.join(out_dir,f"emma-sculpt-candidate-{name}.png")
    bpy.ops.render.render(write_still=True)

candidate=os.path.join(out_dir,"emma-sculpt-candidate.glb")
bpy.ops.object.select_all(action="SELECT")
bpy.ops.export_scene.gltf(filepath=candidate,export_format="GLB",use_selection=False,export_image_format="JPEG",export_jpeg_quality=92)

report={
 "status":"isolated_proportional_sculpt_candidate_not_reference_verified",
 "source_glb":src,
 "candidate_glb":candidate,
 "candidate_bytes":os.path.getsize(candidate),
 "head_vertex_count":len(ids),
 "head_bounds_min":list(lo),
 "head_bounds_max":list(hi),
 "sculpt_keys":metrics,
 "reference_landmark_fit":{
  "guide":"cloud/emma-reconstruction/emma-reference-landmarks.json",
  "eye_z_fraction":reference_z_fraction("left_eye_center"),
  "brow_z_fraction":(reference_z_fraction("left_brow_center")+reference_z_fraction("right_brow_center"))*.5,
  "cheek_z_fraction":reference_z_fraction("cheek_center"),
  "jaw_z_fraction":reference_z_fraction("jaw_center"),
  "nose_bridge_z_fraction":reference_z_fraction("nose_bridge_midpoint"),
  "mouth_z_fraction":reference_z_fraction("mouth_center"),
  "chin_z_fraction":0.0
 },
 "combined_keys_enabled_for_previews":True,
 "four_view_previews":[f"emma-sculpt-candidate-{n}.png" for n,_ in views],
 "limitations":[
  "The uploaded Emma reference image is not available as a readable image file inside this Blender job, so pixel-based multi-view landmark fitting has not been performed.",
  "The current licensed base mesh has a tied-up bun and short rear hair; this candidate does not yet replace it with Emma's long wavy chestnut hairstyle.",
  "This is a restrained geometric proportion candidate, not a final likeness and must not replace the production asset until visual review against all four reference views."
 ]
}
with open(os.path.join(out_dir,"emma-sculpt-candidate.json"),"w",encoding="utf-8") as f:
    json.dump(report,f,indent=2)
print(json.dumps(report,indent=2))
