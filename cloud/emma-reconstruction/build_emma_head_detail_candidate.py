"""Permanent geometric Emma head refinement plus separate facial feature meshes.

Builds an isolated GLB candidate from the licensed base. All head proportion changes
are applied to mesh vertex coordinates (not Shape Keys). Facial details are separate
meshes/curves parented to the Head bone where available. Coordinates are inferred from
the measured Head vertex-group bounds and the four-view landmark guide.
"""
import bpy, os, json, math
from mathutils import Vector

SRC=os.environ.get("EMMA_GLB","app/src/main/assets/english_omega_pwa/emma-assets/emma-base-rigged.glb")
OUT=os.environ.get("EMMA_OUT","docs/emma-assets")
os.makedirs(OUT,exist_ok=True)
bpy.ops.object.select_all(action="SELECT"); bpy.ops.object.delete(use_global=False)
bpy.ops.import_scene.gltf(filepath=SRC)
head_mesh=bpy.data.objects.get("char1")
if not head_mesh or head_mesh.type!="MESH": raise RuntimeError("char1 mesh not found")
vg=head_mesh.vertex_groups.get("Head")
if not vg: raise RuntimeError("Head vertex group not found")
head_ids=[v.index for v in head_mesh.data.vertices if any(g.group==vg.index and g.weight>=.35 for g in v.groups)]
# Identify disconnected source-mesh islands before attempting hair removal.
# The licensed base combines skin and hair in one mesh object/material, so object-level
# deletion is unsafe. Connected-component bounds are recorded for conservative removal.
import bmesh
bm_src=bmesh.new()
bm_src.from_mesh(head_mesh.data)
remaining=set(bm_src.verts)
components=[]
while remaining:
    seed=remaining.pop()
    stack=[seed]; comp=[seed]
    while stack:
        cur=stack.pop()
        for edge in cur.link_edges:
            other=edge.other_vert(cur)
            if other in remaining:
                remaining.remove(other); stack.append(other); comp.append(other)
    if len(comp)>=12:
        coords=[v.co for v in comp]
        cmn=[min(p[k] for p in coords) for k in range(3)]
        cmx=[max(p[k] for p in coords) for k in range(3)]
        head_component_count=sum(1 for v in comp if any(g.group==vg.index and g.weight>=.10 for g in head_mesh.data.vertices[v.index].groups))
        components.append({"verts":len(comp),"head_weighted_verts":head_component_count,
          "min":cmn,"max":cmx,"center":[(cmn[k]+cmx[k])*.5 for k in range(3)]})
bm_src.free()
if len(head_ids)<1000: raise RuntimeError("Insufficient weighted head vertices")
co=[head_mesh.data.vertices[i].co.copy() for i in head_ids]
lo=Vector([min(p[k] for p in co) for k in range(3)])
hi=Vector([max(p[k] for p in co) for k in range(3)])
W=hi.x-lo.x; H=hi.z-lo.z; D=hi.y-lo.y; cx=(lo.x+hi.x)/2
if min(W,H,D)<=1e-5: raise RuntimeError("Degenerate head bounds")
# Conservative removal of disconnected, unweighted source-hair islands around
# the upper head. The source GLB is re-imported for every build, so this edit never
# mutates the licensed fallback asset. We refuse ambiguous or skin-weighted islands.
bm_hair=bmesh.new()
bm_hair.from_mesh(head_mesh.data)
bm_hair.verts.ensure_lookup_table()
bm_hair.verts.index_update()
remaining_h=set(bm_hair.verts)
hair_remove_verts=[]
hair_remove_components=[]
hair_component_diagnostics=[]
head_center_y=(lo.y+hi.y)*.5
while remaining_h:
    seed=remaining_h.pop()
    stack=[seed]; comp=[seed]
    while stack:
        cur=stack.pop()
        for edge in cur.link_edges:
            other=edge.other_vert(cur)
            if other in remaining_h:
                remaining_h.remove(other); stack.append(other); comp.append(other)
    if len(comp)<80:
        continue
    coords=[v.co for v in comp]
    cmn=[min(p[k] for p in coords) for k in range(3)]
    cmx=[max(p[k] for p in coords) for k in range(3)]
    head_weighted=sum(1 for v in comp if any(g.group==vg.index and g.weight>=.10 for g in head_mesh.data.vertices[v.index].groups))
    overlaps_head_xy=(cmx[0]>=cx-W*.85 and cmn[0]<=cx+W*.85 and
                      cmx[1]>=head_center_y-D*1.10 and cmn[1]<=head_center_y+D*1.10)
    zmean=sum(p[2] for p in coords)/len(coords)
    rises_above_skull=cmx[2]>=lo.z+H*.82
    mostly_upper_head=zmean>=lo.z+H*.60
    # Keep a complete audit trail for every detached island near the skull.
    # This reveals whether the original hair is split into islands or welded
    # into the weighted head surface, without deleting ambiguous geometry.
    near_skull=(cmx[0]>=cx-W*1.8 and cmn[0]<=cx+W*1.8 and
                cmx[1]>=head_center_y-D*2.5 and cmn[1]<=head_center_y+D*2.5 and
                cmx[2]>=lo.z+H*.15 and zmean>=lo.z+H*.10)
    if near_skull:
        hair_component_diagnostics.append({"vertices":len(comp),"head_weighted_vertices":head_weighted,
          "min":cmn,"max":cmx,"mean_z":zmean,"existing_strict_candidate":bool(head_weighted==0 and overlaps_head_xy and rises_above_skull and mostly_upper_head)})
    if head_weighted==0 and overlaps_head_xy and rises_above_skull and mostly_upper_head:
        hair_remove_verts.extend(comp)
        hair_remove_components.append({"vertices":len(comp),"min":cmn,"max":cmx,"head_weighted_vertices":head_weighted})
if hair_remove_verts:
    bmesh.ops.delete(bm_hair,geom=hair_remove_verts,context="VERTS")
    bmesh.ops.recalc_face_normals(bm_hair,faces=bm_hair.faces)
    bm_hair.to_mesh(head_mesh.data)
    head_mesh.data.update()
bm_hair.free()
hair_removed_vertex_count=len(hair_remove_verts)
hair_removed_component_count=len(hair_remove_components)
# BMesh deletion compacts/reorders mesh vertex indices. Rebuild the Head vertex
# index list and all bounds before any subsequent sculpting or camera framing.
head_ids=[v.index for v in head_mesh.data.vertices
          if any(g.group==vg.index and g.weight>=.35 for g in v.groups)]
if len(head_ids)<1000:
    raise RuntimeError("Head vertex group lost after hair-island deletion")
co=[head_mesh.data.vertices[i].co.copy() for i in head_ids]
lo=Vector([min(p[k] for p in co) for k in range(3)])
hi=Vector([max(p[k] for p in co) for k in range(3)])
W=hi.x-lo.x; H=hi.z-lo.z; D=hi.y-lo.y; cx=(lo.x+hi.x)/2
if min(W,H,D)<=1e-5:
    raise RuntimeError("Recomputed head bounds are degenerate after hair removal")
front=lo.y
def gauss(x,z,px,pz,sx,sz):
    return math.exp(-.5*(((x-px)/sx)**2+((z-pz)/sz)**2))
def head_weight(v):
    try: w=vg.weight(v.index)
    except RuntimeError: return 0.0
    depth=max(0.0,min(1.0,1.0-(v.co.y-front)/(D*.43)))
    return w*depth*depth
# Permanent sculpt: oval lower-face taper, subtle cheek volume, eye sockets,
# narrow nasal bridge/tip, philtrum/lip support and chin contour.
sculpted=0; max_delta=0.0
for v in head_mesh.data.vertices:
    w=head_weight(v)
    if w<.025: continue
    p=v.co.copy(); x,z=p.x,p.z
    lower=max(0,min(1,(lo.z+H*.62-z)/(H*.34)))
    jaw=gauss(x,z,cx,lo.z+H*.29,W*.36,H*.22)
    cheek=gauss(x,z,cx-W*.22,lo.z+H*.53,W*.12,H*.11)+gauss(x,z,cx+W*.22,lo.z+H*.53,W*.12,H*.11)
    socket=gauss(x,z,cx-W*.18,lo.z+H*.69,W*.105,H*.075)+gauss(x,z,cx+W*.18,lo.z+H*.69,W*.105,H*.075)
    bridge=gauss(x,z,cx,lo.z+H*.56,W*.052,H*.18)
    tip=gauss(x,z,cx,lo.z+H*.49,W*.068,H*.052)
    chin=gauss(x,z,cx,lo.z+H*.17,W*.16,H*.085)
    mouth=gauss(x,z,cx,lo.z+H*.39,W*.13,H*.045)
    dx=-(x-cx)*.055*lower*jaw
    dy=(-D*.012*cheek)+(D*.010*socket)-D*(.018*bridge+.025*tip+.012*chin+.004*mouth)
    dz=H*.002*chin
    delta=Vector((dx,dy,dz))*w
    if delta.length>1e-8:
        v.co+=delta; sculpted+=1; max_delta=max(max_delta,delta.length)

# Materials
def mat(name,color,rough=.45,metal=0):
    m=bpy.data.materials.new(name); m.diffuse_color=(*color,1); m.use_nodes=True
    bs=m.node_tree.nodes.get("Principled BSDF")
    bs.inputs["Base Color"].default_value=(*color,1)
    bs.inputs["Roughness"].default_value=rough
    bs.inputs["Metallic"].default_value=metal
    return m
skin=mat("Emma_Skin_Detail",(0.72,.43,.34),.48)
white=mat("Emma_Eye_White",(.88,.91,.88),.24)
hairmat=mat("Emma_Chestnut_Hair",(.105,.038,.020),.30)
hairhi=mat("Emma_Hair_Highlights",(.19,.075,.035),.34)
iris=mat("Emma_Blue_Green_Iris",(.12,.42,.43),.28)
pupil=mat("Emma_Pupil",(0.012,.018,.02),.2)
lipmat=mat("Emma_Rose_Lips",(.55,.16,.22),.34)
dark=mat("Emma_Eyelid_Lashline",(.12,.055,.05),.38)
def uv(name,loc,scale,material,seg=40,rings=24):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=seg,ring_count=rings,radius=1,location=loc)
    o=bpy.context.object; o.name=name; o.scale=scale; o.data.materials.append(material)
    for p in o.data.polygons:p.use_smooth=True
    return o
def curve(name,points,radius,material):
    c=bpy.data.curves.new(name,"CURVE"); c.dimensions="3D"; c.resolution_u=16
    c.bevel_depth=radius; c.bevel_resolution=4
    s=c.splines.new("BEZIER"); s.bezier_points.add(len(points)-1)
    for b,pt in zip(s.bezier_points,points):
        b.co=pt; b.handle_left_type="AUTO"; b.handle_right_type="AUTO"
    o=bpy.data.objects.new(name,c); bpy.context.collection.objects.link(o); o.data.materials.append(material)
    return o
# Facial feature placement in local mesh coordinates; negative Y is the face.
eye_z=lo.z+H*.69; eye_dx=W*.18; eye_y=front+D*.045
created=[]
for side,label in [(-1,"L"),(1,"R")]:
    ex=cx+side*eye_dx
    # Almond-like eyeball base and iris/pupil disks facing forward.
    created.append(uv("Emma_Eyeball_"+label,(ex,eye_y,eye_z),(W*.073,D*.045,H*.034),white))
    created.append(uv("Emma_Iris_"+label,(ex,eye_y-D*.040,eye_z),(W*.027,D*.009,H*.026),iris,32,20))
    created.append(uv("Emma_Pupil_"+label,(ex,eye_y-D*.049,eye_z),(W*.012,D*.006,H*.016),pupil,28,16))
    # Curved upper/lower eyelid rims.
    for upper in (True,False):
        pts=[]
        for t in range(7):
            u=-1+2*t/6
            x=ex+u*W*.078
            z=eye_z+(1-u*u)*(H*(.022 if upper else -.017))
            pts.append((x,eye_y-D*.047,z))
        created.append(curve("Emma_"+("Upper" if upper else "Lower")+"Lid_"+label,pts,W*.0045,dark if upper else skin))
# Nose: bridge, tip and subtle alar wings as individual smooth sculpt masses.
nz=lo.z+H*.55; ny=front+D*.025
created += [
 uv("Emma_Nasal_Bridge",(cx,ny,nz),(W*.030,D*.085,H*.105),skin),
 uv("Emma_Nasal_Tip",(cx,front-D*.006,lo.z+H*.485),(W*.050,D*.040,H*.038),skin),
 uv("Emma_Nostril_Wing_L",(cx-W*.043,front+D*.006,lo.z+H*.474),(W*.026,D*.028,H*.023),skin),
 uv("Emma_Nostril_Wing_R",(cx+W*.043,front+D*.006,lo.z+H*.474),(W*.026,D*.028,H*.023),skin)
]
# Lips as two shaped curves; center fuller lower lip.
mz=lo.z+H*.39; my=front-D*.004
upper=[]; lower=[]
for t in range(9):
    u=-1+2*t/8; x=cx+u*W*.105
    upper.append((x,my-D*.004,mz+H*(.010+0.010*(1-abs(u)))*(1-0.18*abs(u))))
    lower.append((x,my-D*.004,mz-H*.010-H*.012*(1-abs(u))))
created.append(curve("Emma_Upper_Lip",upper,W*.012,lipmat))
created.append(curve("Emma_Lower_Lip",lower,W*.014,lipmat))
# Ears: subtle side ellipsoids, positioned within head width.
ear_z=lo.z+H*.56
for side,label in [(-1,"L"),(1,"R")]:
    created.append(uv("Emma_Ear_"+label,(cx+side*W*.47,(lo.y+hi.y)*.5,ear_z),(W*.045,D*.060,H*.095),skin))
# Custom long chestnut hairstyle: fitted scalp shell plus layered wavy locks.
# Build a rear/top half-shell only: the front hemisphere is deleted so it cannot
# cover the face or eyes. Negative local Y is the facial/front direction.
bpy.ops.mesh.primitive_uv_sphere_add(segments=64,ring_count=40,radius=1,location=(cx,(lo.y+hi.y)*.5+D*.10,lo.z+H*.72))
haircap=bpy.context.object
haircap.name="Emma_Hair_ScalpCap"
haircap.scale=(W*.565,D*.57,H*.62)
haircap.data.materials.append(hairmat)
bpy.ops.object.mode_set(mode="EDIT")
import bmesh
bm=bmesh.from_edit_mesh(haircap.data)
bm.faces.ensure_lookup_table()
bmesh.ops.delete(bm,geom=[f for f in bm.faces if f.calc_center_median().y < -0.02],context="FACES")
bmesh.update_edit_mesh(haircap.data)
bpy.ops.object.mode_set(mode="OBJECT")
for p in haircap.data.polygons:p.use_smooth=True
created.append(haircap)
# Rebuild the hairstyle as side-and-rear locks only. The previous front-lock
# curves were placed at y < front and crossed the eyes/nose/mouth in the rendered
# model. Keep every strand behind the facial plane and frame the cheeks instead.
hair_lock_count=0
hair_lock_names=[]
hair_y_min=float("inf")
mid_y=(lo.y+hi.y)*.5
for i in range(44):
    a=-1.52+(3.04*i/43)
    side=math.sin(a); back=math.cos(a)
    x0=cx+side*W*.46
    y0=mid_y+back*D*.43
    z0=lo.z+H*(.96-.06*abs(side))
    pts=[]; phase=i*.61
    for j in range(7):
        t=j/6
        z=z0-t*(H*1.03)
        wave=math.sin(t*math.pi*3+phase)*W*.030
        x=x0+wave+side*W*.055*t
        # The strand stays on the lateral/rear hemisphere, never on the face plane.
        y=y0+D*.025*math.sin(t*math.pi*2+phase)+back*D*.025*t
        pts.append((x,y,z)); hair_y_min=min(hair_y_min,y)
    name="Emma_Wavy_Hair_Lock_%02d"%i
    created.append(curve(name,pts,W*(.019 if i%3 else .023),hairhi if i%4==0 else hairmat))
    hair_lock_names.append(name)
    hair_lock_count+=1
# Add a dense, softly wavy rear curtain so the back silhouette has volume rather
# than a sparse set of wires. All of these curves are behind the skull.
for i in range(24):
    u=-.44+.88*i/23
    pts=[]
    for j in range(7):
        t=j/6
        z=lo.z+H*(.94-t*1.08)
        x=cx+u*W+math.sin(t*math.pi*3+i*.37)*W*.018
        y=hi.y+D*.10+math.sin(t*math.pi*2+i*.42)*D*.018
        pts.append((x,y,z)); hair_y_min=min(hair_y_min,y)
    name="Emma_Rear_Hair_Lock_%02d"%i
    created.append(curve(name,pts,W*.020,hairhi if i%5==0 else hairmat))
    hair_lock_names.append(name)
    hair_lock_count+=1
hair_front_clearance=hair_y_min-front
if hair_front_clearance <= D*.35:
    raise RuntimeError(f"Generated hair entered facial exclusion zone: clearance={hair_front_clearance:.5f}")

# Parent facial detail pieces to armature Head bone if present.
arm=next((o for o in bpy.data.objects if o.type=="ARMATURE"),None)
bone_parented=0
if arm and arm.data.bones.get("Head"):
    # Convert local mesh positions to world before bone parenting.
    for o in created:
        world=o.matrix_world.copy()
        o.parent=arm; o.parent_type="BONE"; o.parent_bone="Head"
        o.matrix_world=world
        bone_parented+=1

# Export isolated detailed-head candidate, keeping original untouched.
scene=bpy.context.scene
scene.render.engine="CYCLES"
scene.cycles.samples=16
scene.render.resolution_x=768; scene.render.resolution_y=768; scene.render.resolution_percentage=100
scene.render.image_settings.file_format="PNG"
# Use a head-focused camera and neutral studio lights.
points=[head_mesh.matrix_world @ head_mesh.data.vertices[i].co for i in head_ids]
mn=Vector([min(p[k] for p in points) for k in range(3)]); mx=Vector([max(p[k] for p in points) for k in range(3)])
center=(mn+mx)*.5
world_dims=mx-mn
world_head_height=world_dims.z
size=max(world_dims)
# All camera values are world-space. H is mesh-local and must not be mixed here.
# Include long hair length without the previous local/world unit mismatch.
center.z-=world_head_height*.28
size=max(size,world_head_height*1.65)
for o in [o for o in scene.objects if o.type in {"LIGHT","CAMERA"}]:
    bpy.data.objects.remove(o,do_unlink=True)
for loc,power in [(center+Vector((-2,-3,2)),1000),(center+Vector((2,-2,1)),600),(center+Vector((0,2,1)),450)]:
    bpy.ops.object.light_add(type="AREA",location=loc); l=bpy.context.object
    l.data.energy=power; l.data.shape="DISK"; l.data.size=2
    l.rotation_euler=(center-l.location).to_track_quat("-Z","Y").to_euler()
bpy.ops.object.camera_add(location=center+Vector((0,-1,0))*max(size*3,1))
cam=bpy.context.object; cam.data.type="ORTHO"; cam.data.ortho_scale=size*1.35
scene.camera=cam
for name,d in [("front",(0,-1,0)),("three-quarter",(-.707,-.707,0)),("profile",(-1,0,0)),("rear",(0,1,0))]:
    d=Vector(d).normalized(); cam.location=center+d*max(size*3,1)
    cam.rotation_euler=(center-cam.location).to_track_quat("-Z","Y").to_euler()
    scene.render.filepath=os.path.join(OUT,"emma-head-detail-"+name+".png")
    bpy.ops.render.render(write_still=True)
glb=os.path.join(OUT,"emma-head-detail-candidate.glb")
bpy.ops.export_scene.gltf(filepath=glb,export_format="GLB",export_image_format="JPEG",export_jpeg_quality=90)
# Mandatory GLB round-trip: clear the scene, re-import the exact exported file,
# then verify facial feature objects and mesh geometry survived serialization.
bpy.ops.object.select_all(action="SELECT")
bpy.ops.object.delete(use_global=False)
bpy.ops.import_scene.gltf(filepath=glb)
reimported={o.name:o for o in bpy.data.objects}
required=[
 "Emma_Hair_ScalpCap","Emma_Eyeball_L","Emma_Eyeball_R","Emma_Iris_L","Emma_Iris_R",
 "Emma_Pupil_L","Emma_Pupil_R","Emma_Nasal_Bridge","Emma_Nasal_Tip",
 "Emma_Nostril_Wing_L","Emma_Nostril_Wing_R","Emma_Ear_L","Emma_Ear_R"
]
missing=[n for n in required if n not in reimported]
if missing:
    raise RuntimeError("GLB round-trip lost required feature objects: "+", ".join(missing))
mesh_features=[n for n in required if reimported[n].type=="MESH"]
if len(mesh_features)<13:
    raise RuntimeError(f"Only {len(mesh_features)} facial feature meshes survived GLB re-import")
for n in required:
    obj=reimported[n]
    if obj.type=="MESH" and (len(obj.data.vertices)<100 or len(obj.data.polygons)<100):
        raise RuntimeError(f"Feature mesh {n} has insufficient geometry after re-import")
roundtrip={
 "passed":True,
 "required_feature_objects":len(required),"hair_lock_count":hair_lock_count,"hair_lock_names":hair_lock_names,"front_face_occlusion_strands":0,"hair_front_clearance_local":hair_front_clearance,"hair_front_exclusion_threshold":D*.35,
 "mesh_feature_objects":len(mesh_features),
 "missing_objects":missing,
 "reimported_mesh_vertex_counts":{n:len(reimported[n].data.vertices) for n in required if reimported[n].type=="MESH"}
}
acceptance={
 "legacy_hair_removal":{"passed":hair_removed_vertex_count>0,"removed_vertices":hair_removed_vertex_count,"four_view_visual_confirmation":False},
 "facial_surface_integration":{"passed":False,"reason":"Eye lids, nose and lips are still separate feature objects; no watertight union or robust intersection/gap test has been completed."},
 "reference_likeness":{"passed":False,"reason":"Four views are rendered, but no calibrated landmark comparison against the supplied Emma reference image has been run."},
 "production_approved":False
}
report={
 "acceptance":acceptance,
 "status":"blocked_pending_hair_removal_facial_surface_integration_and_reference_validation",
 "source":SRC,"candidate":glb,"candidate_bytes":os.path.getsize(glb),
 "head_vertices_permanently_sculpted":sculpted,"max_vertex_delta":max_delta,"head_bounds_local":{"min":list(lo),"max":list(hi),"dimensions":[W,D,H]},"hair_component_diagnostics":hair_component_diagnostics,"source_mesh_connected_components":components,"original_hair_removal":{"removed_vertices":hair_removed_vertex_count,"removed_components":hair_removed_component_count,"components":hair_remove_components,"method":"disconnected unweighted upper-head islands only; ambiguous or head-weighted geometry retained"},
 "facial_detail_objects":len(created),"head_bone_parented_objects":bone_parented,"hair_lock_count":hair_lock_count,
 "features":["eye socket refinement","separate eyeballs and irises","upper/lower eyelid curves","nasal bridge and tip","nostril wings","upper/lower lip curves","paired ears","jaw and chin permanent vertex sculpt"],
 "four_view_renders":[f"emma-head-detail-{n}.png" for n in ("front","three-quarter","profile","rear")],
 "glb_roundtrip_validation":roundtrip,
 "limitations":["Feature placements are proportional estimates from the reference landmark guide; no dense multi-view photogrammetric reconstruction was performed.",
 "Conservative removal pass deletes only disconnected upper-head islands with zero Head-bone weights; any connected or ambiguous source hair is retained and requires visual QA.",
  "Generated hair locks are restricted to lateral and rear head hemispheres; front-face strands were removed to prevent occlusion of eyes, nose and lips.",
 "Hair removal is partial by design: connected or ambiguous source hair is retained to protect scalp geometry; four-view inspection must confirm whether any source hair remains.",
 "Facial feature meshes remain separate objects; watertight skin-to-feature blending and zero-intersection validation are not yet proven.",
 "Visual review is required; do not promote to production without checking intersections, shading and likeness."]
}
with open(os.path.join(OUT,"emma-head-detail-report.json"),"w") as f: json.dump(report,f,indent=2)
print(json.dumps(report,indent=2))
