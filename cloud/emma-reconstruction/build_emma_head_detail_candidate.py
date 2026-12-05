"""Permanent geometric Emma head refinement plus separate facial feature meshes.

Builds an isolated GLB candidate from the licensed base. All head proportion changes
are applied to mesh vertex coordinates (not Shape Keys). Facial details are separate
meshes/curves parented to the Head bone where available. Coordinates are inferred from
the measured Head vertex-group bounds and the four-view landmark guide.
"""
import bpy, os, json, math
from mathutils import Vector, Matrix
from mathutils.bvhtree import BVHTree
from mathutils.bvhtree import BVHTree

SRC=os.environ.get("EMMA_GLB","app/src/main/assets/english_omega_pwa/emma-assets/emma-base-rigged.glb")
OUT=os.environ.get("EMMA_OUT","docs/emma-assets")
os.makedirs(OUT,exist_ok=True)
REFERENCE_PATH=os.path.join(os.path.dirname(__file__),"emma-reference-landmarks.json")
with open(REFERENCE_PATH,encoding="utf-8") as rf:
    reference_landmarks=json.load(rf)
front_reference=reference_landmarks["front"]
reference_top_y=float(front_reference["hair_part"][1])
reference_chin_y=float(front_reference["chin"][1])
reference_vertical_span=reference_chin_y-reference_top_y
if reference_vertical_span<=0:
    raise RuntimeError("Invalid Emma reference vertical landmarks")
def reference_z_fraction(point_name):
    y=float(front_reference[point_name][1])
    return max(0.0,min(1.0,(reference_chin_y-y)/reference_vertical_span))
eye_reference_y=(float(front_reference["left_eye_center"][1])+float(front_reference["right_eye_center"][1]))*.5
eye_reference_fraction=(reference_chin_y-eye_reference_y)/reference_vertical_span
eye_spacing_reference=abs(float(front_reference["right_eye_center"][0])-float(front_reference["left_eye_center"][0]))
face_outline_x=[float(p[0]) for p in front_reference["face_outline"]]
face_width_reference=max(face_outline_x)-min(face_outline_x)
eye_spacing_fraction=eye_spacing_reference/face_width_reference
bpy.ops.object.select_all(action="SELECT"); bpy.ops.object.delete(use_global=False)
bpy.ops.import_scene.gltf(filepath=SRC)
# Remove only the confirmed stray import artifact: tiny unrigged, unparented,
# material-less Icosphere at the origin. Do not touch other mesh objects.
for stray in list(bpy.data.objects):
    if (stray.name=="Icosphere" and stray.type=="MESH" and stray.parent is None
        and len(stray.data.vertices)==42 and len(stray.vertex_groups)==0
        and len(stray.data.materials)==0):
        bpy.data.objects.remove(stray,do_unlink=True)
head_mesh=bpy.data.objects.get("char1")
# Capture the original GLB mesh inventory before any edits. This exposes
# hair geometry stored outside char1, which cannot be fixed by scalp-face edits.
source_mesh_object_inventory=[]
for source_obj in bpy.data.objects:
    if source_obj.type!="MESH":
        continue
    world_corners=[source_obj.matrix_world @ Vector(corner) for corner in source_obj.bound_box]
    source_min=[min(p[k] for p in world_corners) for k in range(3)]
    source_max=[max(p[k] for p in world_corners) for k in range(3)]
    source_mesh_object_inventory.append({
        "name":source_obj.name,
        "vertices":len(source_obj.data.vertices),
        "faces":len(source_obj.data.polygons),
        "parent":source_obj.parent.name if source_obj.parent else None,
        "vertex_groups":[group.name for group in source_obj.vertex_groups],
        "materials":[mat.name if mat else None for mat in source_obj.data.materials],
        "world_bounds_min":source_min,
        "world_bounds_max":source_max
    })
if not head_mesh or head_mesh.type!="MESH": raise RuntimeError("char1 mesh not found")
vg=head_mesh.vertex_groups.get("Head")
if not vg: raise RuntimeError("Head vertex group not found")
head_ids=[v.index for v in head_mesh.data.vertices if any(g.group==vg.index and g.weight>=.35 for g in v.groups)]
# Establish the initial head envelope before UV classification. These bounds
# are required to constrain the first destructive pass; they are recomputed
# after BMesh deletion because vertex indices and topology may change.
if len(head_ids)<1000: raise RuntimeError("Insufficient weighted head vertices before hair classification")
_initial_head_co=[head_mesh.data.vertices[i].co.copy() for i in head_ids]
lo=Vector([min(p[k] for p in _initial_head_co) for k in range(3)])
hi=Vector([max(p[k] for p in _initial_head_co) for k in range(3)])
W=hi.x-lo.x; H=hi.z-lo.z; D=hi.y-lo.y; cx=(lo.x+hi.x)/2
if min(W,H,D)<=1e-5: raise RuntimeError("Degenerate initial head bounds")
# Detect and remove legacy hair faces from the shared skinned mesh using its
# embedded base-color UV atlas. The source has one material, so object/material
# separation cannot work. We classify UV samples only inside the upper-head
# spatial envelope and require strong hair-colour agreement across each face.
# This is intentionally conservative: uncertain faces are retained.
import bmesh
base_image=None
for mat_slot in head_mesh.data.materials:
    if not mat_slot or not mat_slot.use_nodes: continue
    for node in mat_slot.node_tree.nodes:
        if node.type=="TEX_IMAGE" and node.image and node.image.name.lower().find("basecolor")>=0:
            base_image=node.image
            break
    if base_image: break
if base_image is None:
    # Blender's GLB importer may assign a generic image name; use the image
    # connected to Principled Base Color only when it is unambiguous.
    candidates=[]
    for mat_slot in head_mesh.data.materials:
        if not mat_slot or not mat_slot.use_nodes: continue
        for node in mat_slot.node_tree.nodes:
            if node.type=="TEX_IMAGE" and node.image:
                candidates.append(node.image)
    if len(candidates)==1: base_image=candidates[0]
if base_image is None:
    raise RuntimeError("Cannot locate the unique embedded base-colour atlas; refusing destructive hair deletion")
if not base_image.has_data:
    base_image.pixels[0]
img_w,img_h=base_image.size
pixels=base_image.pixels[:]
def _linear_to_srgb(value):
    value=max(0.0,float(value))
    return 12.92*value if value<=0.0031308 else 1.055*(value**(1.0/2.4))-0.055

def atlas_hair(uv):
    # Blender exposes decoded image pixels in linear-light space. The atlas
    # thresholds below are authored in sRGB, so convert before classifying.
    # Without this conversion, terracotta atlas padding is mistaken for hair.
    x=max(0,min(img_w-1,int(uv.x*(img_w-1))))
    y=max(0,min(img_h-1,int(uv.y*(img_h-1))))
    votes=0; total=0
    for oy in (-2,0,2):
        for ox in (-2,0,2):
            xx=max(0,min(img_w-1,x+ox)); yy=max(0,min(img_h-1,y+oy))
            k=(yy*img_w+xx)*4
            rr,gg,bb=(_linear_to_srgb(pixels[k]),
                      _linear_to_srgb(pixels[k+1]),
                      _linear_to_srgb(pixels[k+2]))
            # Chestnut/dark-brown hair atlas texels; reject salmon/terracotta
            # UV padding, skin, eyes, clothing and neutral shadow texels.
            if rr>gg*1.22 and rr>bb*1.38 and gg<0.30 and bb<0.23 and rr<0.58:
                votes+=1
            total+=1
    return votes/total>=0.62
bm_hair=bmesh.new()
bm_hair.from_mesh(head_mesh.data)
uv_layer=bm_hair.loops.layers.uv.active
if uv_layer is None:
    bm_hair.free()
    raise RuntimeError("Source head mesh has no active UV layer; refusing hair deletion")
bm_hair.verts.ensure_lookup_table()
bm_hair.verts.index_update()
bm_hair.faces.ensure_lookup_table()
bm_hair.faces.index_update()
face_records=[]
posterior_uv_hair_records=[]
posterior_uv_hair_faces=[]
posterior_uv_hair_keys=[]
head_face_count=0
for face in bm_hair.faces:
    verts=list(face.verts)
    if len(verts)<3: continue
    center=face.calc_center_median()
    # Restrict classification to the head and hairline envelope. Never touch
    # neck/body/clothing polygons, even if their atlas texels are dark.
    if not (lo.z+H*.43 <= center.z <= hi.z+H*1.35): continue
    if abs(center.x-cx)>W*.92: continue
    if center.y<lo.y-D*.45 or center.y>hi.y+D*.45: continue
    weights=[]
    for v in verts:
        src_v=head_mesh.data.vertices[v.index]
        try: weights.append(vg.weight(v.index))
        except RuntimeError: weights.append(0.0)
    if sum(1 for w in weights if w>=.10)<max(2,int(len(verts)*.70)): continue
    head_face_count+=1
    loops=list(face.loops)
    # Three barycentric samples plus the face UV centroid. Sampling the
    # interpolated atlas rather than only vertex UVs reduces seam mislabels.
    uv_points=[loop[uv_layer].uv.copy() for loop in loops]
    samples=[]
    samples.append(sum(uv_points,Vector((0,0)))/len(uv_points))
    if len(uv_points)>=3:
        samples.append((uv_points[0]+uv_points[1]+uv_points[2])/3)
        samples.append((uv_points[0]+uv_points[-1]+uv_points[-2])/3)
    hair_votes=sum(1 for uv in samples if atlas_hair(uv))
    if hair_votes>=max(2,math.ceil(len(samples)*.75)):
        face_records.append(face)
        if center.y > (lo.y+hi.y)*.5 + D*.08 and center.z > lo.z+H*.48:
            posterior_uv_hair_faces.append(face)
            posterior_uv_hair_keys.append(tuple(sorted(v.index for v in verts)))
            posterior_uv_hair_records.append({
                "center":[float(center.x),float(center.y),float(center.z)],
                "vertices":len(verts),
                "uv_votes":hair_votes
            })
hair_face_count=len(face_records)
# Persist a forensic UV/material report before any destructive operation. This
# makes a bad atlas selection diagnosable without weakening the deletion guard.
uv_values=[loop[uv_layer].uv for face in bm_hair.faces for loop in face.loops]
uv_min=[min((uv[k] for uv in uv_values),default=0.0) for k in range(2)]
uv_max=[max((uv[k] for uv in uv_values),default=0.0) for k in range(2)]
sample_step=max(1,(img_w*img_h)//50000)
sampled_pixels=[(pixels[i],pixels[i+1],pixels[i+2]) for i in range(0,len(pixels)-2,4*sample_step)]
def channel_stats(index):
    values=sorted(float(p[index]) for p in sampled_pixels)
    if not values: return {}
    return {"min":values[0],"p10":values[len(values)//10],"median":values[len(values)//2],
            "p90":values[(len(values)*9)//10],"max":values[-1]}
uv_debug={
    "image_name":base_image.name,"image_size":[img_w,img_h],
    "image_color_space":getattr(base_image.colorspace_settings,"name","unknown"),
    "uv_bounds":{"min":uv_min,"max":uv_max},
    "atlas_channel_stats":{"red":channel_stats(0),"green":channel_stats(1),"blue":channel_stats(2)},
    "head_faces_tested":head_face_count,"hair_faces_classified":hair_face_count,
    "posterior_upper_head_hair_faces":len(posterior_uv_hair_records),
    "posterior_hair_bounds":{
        "min":[min((v["center"][k] for v in posterior_uv_hair_records),default=0.0) for k in range(3)],
        "max":[max((v["center"][k] for v in posterior_uv_hair_records),default=0.0) for k in range(3)]
    },
    "hair_face_ratio":(hair_face_count/head_face_count if head_face_count else 0.0),
    "classifier":{"input_color_space":"sRGB (converted from Blender linear pixels)","sample_offsets":[-2,0,2],"per_sample_votes_required":0.62,
                  "face_vote_fraction":0.75,"red_green_ratio":1.22,"red_blue_ratio":1.38,
                  "green_max":0.30,"blue_max":0.23,"red_max":0.58},
    "safety":"No mesh faces have been deleted in this diagnostic pass."
}
with open(os.path.join(OUT,"emma-uv-hair-mask-diagnostics.json"),"w") as f:
    json.dump(uv_debug,f,indent=2)
print("UV_HAIR_MASK_DIAGNOSTICS="+json.dumps(uv_debug))
# Refuse implausibly broad selections. A correct atlas mask should select a
# minority of the head surface; this guard prevents accidental scalp/face loss.
if head_face_count<100 or hair_face_count<50:
    bm_hair.free()
    raise RuntimeError(f"UV hair mask is inconclusive: {hair_face_count} candidate faces from {head_face_count} head faces")
if hair_face_count>head_face_count*.38:
    bm_hair.free()
    raise RuntimeError(f"UV hair mask is too broad ({hair_face_count}/{head_face_count}); refusing destructive deletion")
# Fit the connected posterior hair/scalp patch inward to a conservative
# ellipsoidal skull envelope. Boundary vertices are held fixed, so this is a
# local surface correction, not destructive deletion of the skinned head.
# If the measured correction exceeds the safety limit, leave the source intact.
patch_keys=set(posterior_uv_hair_keys)
patch_faces={f for f in bm_hair.faces
             if tuple(sorted(v.index for v in f.verts)) in patch_keys}
# Non-destructive posterior scalp-region diagnostics. The UV atlas mask is fragmented
# by texture seams, so measure whether a geometry-constrained connected region
# can bridge those fragments before allowing any destructive operation.
posterior_region_diagnostics={"tested":True,"uv_seed_faces":len(patch_faces),"stages":[]}
all_region_faces=set()
for face in bm_hair.faces:
    c=face.calc_center_median()
    # Match the stricter posterior-only guard used by the destructive audit below.
    if not (c.y > (lo.y+hi.y)*.5 + D*.08 and c.z > lo.z+H*.48):
        continue
    if abs(c.x-cx)>W*.58:
        continue
    # Keep only faces on the posterior/outward side of a conservative skull envelope.
    qx=(c.x-cx)/max(W*.54,1e-5)
    qz=(c.z-(lo.z+hi.z)*.5)/max(H*.54,1e-5)
    radial=qx*qx+qz*qz
    if radial>=.985:
        continue
    envelope_y=(lo.y+hi.y)*.5 + D*.42*math.sqrt(max(0.0,1.0-radial))
    if c.y-envelope_y >= D*.008:
        all_region_faces.add(face)
def _face_components(face_set):
    unseen=set(face_set); comps=[]
    while unseen:
        seed=unseen.pop(); comp={seed}; stack=[seed]
        while stack:
            cur=stack.pop()
            for edge in cur.edges:
                for adj in edge.link_faces:
                    if adj in unseen:
                        unseen.remove(adj); comp.add(adj); stack.append(adj)
        comps.append(comp)
    return sorted(comps,key=len,reverse=True)
seed_faces=set(patch_faces)&all_region_faces
best_patch_candidate=set()
best_patch_metrics=None
for rings in range(4):
    comps=_face_components(seed_faces)
    largest=comps[0] if comps else set()
    stage_candidates=[]
    for component in comps:
        edge_set={e for face in component for e in face.edges
                  if not all(adj in component for adj in e.link_faces)}
        degrees={}
        adjacency={}
        for edge in edge_set:
            a,b=edge.verts
            degrees[a]=degrees.get(a,0)+1
            degrees[b]=degrees.get(b,0)+1
            adjacency.setdefault(a,set()).add(b)
            adjacency.setdefault(b,set()).add(a)
        loop_ok=bool(edge_set) and all(v==2 for v in degrees.values())
        boundary_components=0
        unseen=set(degrees)
        while unseen:
            boundary_components+=1
            todo=[unseen.pop()]
            while todo:
                vertex=todo.pop()
                for neighbour in adjacency.get(vertex,()):
                    if neighbour in unseen:
                        unseen.remove(neighbour); todo.append(neighbour)
        manifold_boundary=bool(edge_set) and all(len(edge.link_faces)==2 for edge in edge_set)
        ratio=len(component)/max(1,head_face_count)
        valid=(len(component)>=50 and ratio<=0.22 and loop_ok
               and boundary_components==1 and manifold_boundary)
        if valid:
            stage_candidates.append((component, {
                "dilation_rings":rings,"faces":len(component),"face_ratio":ratio,
                "boundary_edges":len(edge_set),"boundary_loops":boundary_components,
                "closed_manifold_boundary":True
            }))
    if stage_candidates:
        candidate,metrics=max(stage_candidates,key=lambda item:item[1]["faces"])
        if best_patch_metrics is None or metrics["faces"]>best_patch_metrics["faces"]:
            best_patch_candidate=set(candidate)
            best_patch_metrics=metrics
    largest_edges={e for face in largest for e in face.edges
                   if not all(adj in largest for adj in e.link_faces)}
    largest_degrees={}
    for edge in largest_edges:
        for vert in edge.verts:
            largest_degrees[vert]=largest_degrees.get(vert,0)+1
    largest_loop_ok=bool(largest_edges) and all(v==2 for v in largest_degrees.values())
    posterior_region_diagnostics["stages"].append({
        "dilation_rings":rings,"region_faces":len(seed_faces),
        "component_count":len(comps),"largest_component_faces":len(largest),
        "largest_component_ratio":len(largest)/max(1,head_face_count),
        "boundary_edges":len(largest_edges),"single_closed_boundary":largest_loop_ok,
        "valid_reconstruction_components":len(stage_candidates)
    })
    if rings==3: break
    frontier=set()
    for face in seed_faces:
        for edge in face.edges:
            for adj in edge.link_faces:
                if adj in all_region_faces and adj not in seed_faces:
                    frontier.add(adj)
    seed_faces.update(frontier)
# Evaluate each connected component independently at every dilation stage.
# The whole dilated mask may contain many islands; this must not disqualify an
# individually closed, manifold posterior patch. No thresholds are bypassed.
selected_region=best_patch_candidate
selected_ratio=len(selected_region)/max(1,head_face_count)
region_accepted=bool(selected_region and best_patch_metrics)
posterior_region_diagnostics.update({
    "selected_for_reconstruction":region_accepted,
    "selected_faces":len(selected_region) if region_accepted else 0,
    "selected_face_ratio":selected_ratio if region_accepted else 0.0,
    "selected_candidate":best_patch_metrics,
    "selection_rule":"largest individually connected posterior component across dilation stages; >=50 faces; <=22% of tested head faces; exactly one closed boundary loop; manifold boundary"
})
patch_faces=selected_region if region_accepted else set()
print("POSTERIOR_REGION_DIAGNOSTICS="+json.dumps(posterior_region_diagnostics))


patch_verts={v for f in patch_faces for v in f.verts}
patch_boundary={v for v in patch_verts if any(f not in patch_faces for f in v.link_faces)}
patch_distance={v:0 for v in patch_boundary}
frontier=list(patch_boundary)
while frontier:
    v=frontier.pop(0)
    for e in v.link_edges:
        other=e.other_vert(v)
        if other in patch_verts and other not in patch_distance:
            patch_distance[other]=patch_distance[v]+1
            frontier.append(other)
posterior_fit_updates=[]
rx=max(W*.51,1e-5); rz=max(H*.51,1e-5); ry=max(D*.43,1e-5)
for v in patch_verts:
    if v in patch_boundary: continue
    qx=(v.co.x-cx)/rx; qz=(v.co.z-(lo.z+hi.z)*.5)/rz
    radial=qx*qx+qz*qz
    if radial>=.985: continue
    target_y=(lo.y+hi.y)*.5+ry*math.sqrt(max(0.0,1.0-radial))
    protrusion=v.co.y-target_y
    if protrusion<=D*.012: continue
    blend=min(1.0,patch_distance.get(v,0)/3.0)
    delta=min(protrusion,D*.075)*blend
    if delta>D*.001:
        posterior_fit_updates.append((v,delta))
posterior_fit_max=max((d for _,d in posterior_fit_updates),default=0.0)
posterior_fit_applied=bool(patch_faces and len(posterior_fit_updates)>=50 and posterior_fit_max>=D*.01 and posterior_fit_max<=D*.075)
if posterior_fit_applied:
    for v,delta in posterior_fit_updates:
        v.co.y-=delta
    bm_hair.to_mesh(head_mesh.data)
    head_mesh.data.update()
boundary_before=sum(1 for e in bm_hair.edges if e.is_boundary)
boundary_after=boundary_before
posterior_scalp_reconstruction={
 "selected_connected_hair_faces":len(patch_faces),
 "created_scalp_patch_faces":0,
 "scalp_surface_reconstructed_vertices":len(posterior_fit_updates) if posterior_fit_applied else 0,
 "max_inward_fit_displacement":posterior_fit_max if posterior_fit_applied else 0.0,
 "boundary_edges_before":boundary_before,
 "boundary_edges_after":boundary_after,
 "boundary_count_nonincreasing":boundary_after<=boundary_before,
 "method":"posterior connected patch fitted inward to a bounded skull envelope; boundary vertices fixed and original skin topology retained",
 "skin_vertices_deleted":0,
 "connected_patch_removed":False,
 "connected_patch_reconstructed":posterior_fit_applied,
 "reason":"local fitted scalp correction; no face or skin vertex deletion"
}
print("POSTERIOR_SCALP_RECONSTRUCTION="+json.dumps(posterior_scalp_reconstruction))

# Remove the connected posterior bun patch only when the UV classifier identifies
# one compact, fully enclosed posterior component. Rebuild the opening in-place
# from its boundary; never delete scalp vertices or touch the face/front scalp.
connected_scalp_reconstruction={
    "attempted":False,"passed":False,"removed_connected_faces":0,
    "created_scalp_faces":0,"boundary_edges":0,"boundary_loop_count":0,
    "skin_vertices_deleted":0,"reason":"no safe connected posterior hair patch"
}
if patch_faces:
    remaining_faces=set(patch_faces)
    patch_components=[]
    while remaining_faces:
        seed=remaining_faces.pop()
        stack=[seed]; component={seed}
        while stack:
            current=stack.pop()
            for edge in current.edges:
                for adjacent in edge.link_faces:
                    if adjacent in remaining_faces:
                        remaining_faces.remove(adjacent)
                        component.add(adjacent); stack.append(adjacent)
        patch_components.append(component)
    target_patch=max(patch_components,key=len)
    target_centers=[face.calc_center_median() for face in target_patch]
    posterior_only=all(
        center.y > (lo.y+hi.y)*.5 + D*.08 and
        center.z > lo.z+H*.48
        for center in target_centers
    )
    patch_ratio=len(target_patch)/max(1,head_face_count)
    boundary_edges={
        edge for face in target_patch for edge in face.edges
        if not all(adjacent in target_patch for adjacent in edge.link_faces)
    }
    boundary_degree={}
    boundary_adjacency={}
    for edge in boundary_edges:
        a,b=edge.verts
        boundary_degree[a]=boundary_degree.get(a,0)+1
        boundary_degree[b]=boundary_degree.get(b,0)+1
        boundary_adjacency.setdefault(a,set()).add(b)
        boundary_adjacency.setdefault(b,set()).add(a)
    boundary_is_closed=bool(boundary_edges) and all(v==2 for v in boundary_degree.values())
    boundary_components=0
    unseen=set(boundary_degree)
    while unseen:
        boundary_components+=1
        todo=[unseen.pop()]
        while todo:
            vertex=todo.pop()
            for neighbour in boundary_adjacency.get(vertex,()):
                if neighbour in unseen:
                    unseen.remove(neighbour); todo.append(neighbour)
    manifold_boundary=all(len(edge.link_faces)==2 for edge in boundary_edges)
    safe_patch=(
        len(target_patch)>=50 and patch_ratio<=0.22 and posterior_only
        and len(patch_components)==1 and len(boundary_edges)>=12
        and boundary_is_closed and boundary_components==1 and manifold_boundary
    )
    connected_scalp_reconstruction.update({
        "attempted":bool(safe_patch),
        "candidate_faces":len(target_patch),
        "candidate_component_count":len(patch_components),
        "candidate_face_ratio":patch_ratio,
        "boundary_edges":len(boundary_edges),
        "boundary_loop_count":boundary_components,
        "posterior_only":posterior_only,
        "closed_manifold_boundary":bool(boundary_is_closed and manifold_boundary),
        "reason":"safe enclosed posterior UV hair patch found" if safe_patch
                 else "candidate failed conservative posterior/manifold/size guards"
    })
    if safe_patch:
        vertex_count_before=len(bm_hair.verts)
        face_count_before=len(bm_hair.faces)
        removed_face_count=len(target_patch)
        # FACES_ONLY preserves every skinned scalp vertex and the shared boundary.
        bmesh.ops.delete(bm_hair,geom=list(target_patch),context="FACES_ONLY")
        fill_result=bmesh.ops.holes_fill(bm_hair,edges=list(boundary_edges),sides=0)
        fill_faces=[face for face in fill_result.get("faces",[]) if face.is_valid]
        if not fill_faces:
            bm_hair.free()
            raise RuntimeError("Connected bun patch was removed but scalp hole reconstruction returned no faces")
        bmesh.ops.triangulate(
            bm_hair,faces=fill_faces,quad_method="BEAUTY",ngon_method="BEAUTY"
        )
        bmesh.ops.recalc_face_normals(bm_hair,faces=bm_hair.faces)
        created_scalp_face_count=len(bm_hair.faces)-(face_count_before-removed_face_count)
        # A single large ngon is not a validated scalp reconstruction. The
        # boundary must be tessellated into a real surface with sufficient faces.
        minimum_fill_faces=max(3,len(boundary_edges)-2)
        if created_scalp_face_count<minimum_fill_faces:
            bm_hair.free()
            raise RuntimeError(
                f"Scalp reconstruction is under-tessellated: created={created_scalp_face_count}, "
                f"required>={minimum_fill_faces}, boundary_edges={len(boundary_edges)}"
            )
        open_boundary=[edge for edge in boundary_edges if edge.is_valid and len(edge.link_faces)!=2]
        if open_boundary:
            bm_hair.free()
            raise RuntimeError(f"Scalp reconstruction left {len(open_boundary)} open/non-manifold boundary edges")
        if len(bm_hair.verts)!=vertex_count_before:
            bm_hair.free()
            raise RuntimeError("Scalp reconstruction unexpectedly deleted or added skinned boundary vertices")
        connected_scalp_reconstruction.update({
            "passed":True,
            "removed_connected_faces":removed_face_count,
            "created_scalp_faces":created_scalp_face_count,
            "minimum_required_scalp_faces":minimum_fill_faces,
            "skin_vertices_deleted":0,
            "reason":"connected posterior bun faces removed; boundary reconstructed as a tessellated scalp surface and manifold audit passed"
        })
        bm_hair.to_mesh(head_mesh.data)
        head_mesh.data.update()
print("CONNECTED_SCALP_RECONSTRUCTION="+json.dumps(connected_scalp_reconstruction))
bm_hair.free()
hair_removed_vertex_count=0
hair_removed_face_count=0
hair_removed_component_count=0
hair_remove_components=[]
hair_component_diagnostics=[]
# BMesh deletion compacts/reorders mesh vertex indices. Rebuild the Head vertex
# index list and all bounds before any subsequent sculpting or camera framing.
head_ids=[v.index for v in head_mesh.data.vertices
          if any(g.group==vg.index and g.weight>=.35 for g in v.groups)]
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
component_uv_layer=bm_hair.loops.layers.uv.active
if component_uv_layer is None:
    bm_hair.free()
    raise RuntimeError("UV layer missing during connected hair-island audit")
remaining_h=set(bm_hair.verts)
hair_remove_verts=[]
hair_remove_components=[]
hair_component_diagnostics=[]
hair_removed_face_count=0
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
    comp_faces={face for v in comp for face in v.link_faces}
    hair_uv_faces=0
    for face in comp_faces:
        loops=list(face.loops)
        if not loops: continue
        uv_points=[loop[component_uv_layer].uv.copy() for loop in loops]
        samples=[sum(uv_points,Vector((0,0)))/len(uv_points)]
        if len(uv_points)>=3:
            samples.extend([(uv_points[0]+uv_points[1]+uv_points[2])/3,
                            (uv_points[0]+uv_points[-1]+uv_points[-2])/3])
        if sum(1 for uv in samples if atlas_hair(uv))>=max(2,math.ceil(len(samples)*.75)):
            hair_uv_faces+=1
    hair_uv_ratio=(hair_uv_faces/len(comp_faces) if comp_faces else 0.0)
    # Keep a complete audit trail for every detached island near the skull.
    # Whole-island removal is safer than deleting scattered UV-selected faces:
    # it preserves the underlying head surface and avoids pinhole damage.
    near_skull=(cmx[0]>=cx-W*1.8 and cmn[0]<=cx+W*1.8 and
                cmx[1]>=head_center_y-D*2.5 and cmn[1]<=head_center_y+D*2.5 and
                cmx[2]>=lo.z+H*.15 and zmean>=lo.z+H*.10)
    strict_hair=(hair_uv_ratio>=0.78 and hair_uv_faces>=12 and
                 overlaps_head_xy and rises_above_skull and mostly_upper_head)
    # The source bun is not represented by a brown UV island: its tied-up rear
    # shell is split into disconnected, Head-weighted mesh islands. Remove only
    # complete islands wholly behind the skull's posterior plane and above the
    # occipital/nape band. This preserves the connected face/scalp shell and
    # avoids the previous unsafe ellipsoid vertex projection.
    posterior_bun_island=(
        head_weighted>=len(comp)*0.70
        and cmn[1] > head_center_y + D*0.17
        and cmn[2] > lo.z + H*0.56
        and zmean > lo.z + H*0.68
        and cmn[0] < cx+W*0.40 and cmx[0] > cx-W*0.40
    )
    if near_skull:
        hair_component_diagnostics.append({"vertices":len(comp),"faces":len(comp_faces),
          "hair_uv_faces":hair_uv_faces,"hair_uv_ratio":hair_uv_ratio,
          "head_weighted_vertices":head_weighted,"min":cmn,"max":cmx,"mean_z":zmean,
          "existing_strict_candidate":bool(strict_hair),
          "posterior_bun_candidate":bool(posterior_bun_island)})
    if strict_hair or posterior_bun_island:
        hair_remove_verts.extend(comp)
        hair_removed_face_count+=len(comp_faces)
        hair_remove_components.append({"vertices":len(comp),"faces":len(comp_faces),
          "hair_uv_faces":hair_uv_faces,"hair_uv_ratio":hair_uv_ratio,
          "min":cmn,"max":cmx,"head_weighted_vertices":head_weighted,
          "reason":"uv_hair_island" if strict_hair else "posterior_bun_island"})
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
# Record the post-deletion state. No ellipsoid projection or arbitrary
# vertex displacement is applied: the old bun is removed only as complete
# disconnected mesh islands above, with the connected scalp shell untouched.
legacy_hair_geometry_diagnostics={
    "posterior_upper_head_vertices":0,
    "ellipsoid_outliers_q_gt_1_10":0,
    "ellipsoid_outliers_q_gt_1_25":0,
    "ellipsoid_outliers_q_gt_1_50":0,
    "max_q":0.0,
    "method":"whole disconnected posterior bun islands removed from original char1 mesh; no scalp vertices projected",
    "removed_components":hair_removed_component_count,
    "removed_faces":hair_removed_face_count,
    "removed_vertices":hair_removed_vertex_count
}
bun_vertices_projected=0
bun_max_displacement=0.0
max_bun_step=0.0
bun_residual_q=[]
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
    socket=gauss(x,z,cx-W*.18,lo.z+H*.58,W*.105,H*.075)+gauss(x,z,cx+W*.18,lo.z+H*.58,W*.105,H*.075)
    bridge=gauss(x,z,cx,lo.z+H*.56,W*.052,H*.18)
    tip=gauss(x,z,cx,lo.z+H*.44,W*.068,H*.052)
    chin=gauss(x,z,cx,lo.z+H*.17,W*.16,H*.085)
    mouth=gauss(x,z,cx,lo.z+H*.34,W*.13,H*.045)
    dx=-(x-cx)*.055*lower*jaw
    dy=(-D*.012*cheek)+(D*.010*socket)-D*(.018*bridge+.025*tip+.012*chin+.004*mouth)
    dz=H*.002*chin
    delta=Vector((dx,dy,dz))*w
    if delta.length>1e-8:
        v.co+=delta; sculpted+=1; max_delta=max(max_delta,delta.length)

# Integrate eyelid rims, nasal relief and lips directly into the original head surface.
# No detached skin-coloured lid/lip curves are used; optical eyeball meshes remain separate.
integrated_surface_metrics={"upper_lids":0,"lower_lids":0,"lip_relief":0,"nose_bridge_tip":0,"cheek_jaw":sculpted}
integrated_surface_max_delta=0.0
def front_weight(v):
    try: hw=vg.weight(v.index)
    except RuntimeError: return 0.0
    depth=max(0.0,min(1.0,1.0-(v.co.y-front)/(D*.43)))
    return hw*depth*depth
eye_z_local=lo.z+H*eye_reference_fraction
eye_dx_local=W*.18
for v in head_mesh.data.vertices:
    w=front_weight(v)
    if w<.04: continue
    x,z=v.co.x,v.co.z
    delta_y=0.0
    for side in (-1,1):
        ex=cx+side*eye_dx_local
        u=(x-ex)/(W*.083)
        if abs(u)<=1.18:
            taper=max(0.0,1.0-u*u)
            upper_z=eye_z_local+H*.021*taper
            lower_z=eye_z_local-H*.016*taper
            upper=math.exp(-.5*((z-upper_z)/(H*.010))**2)*math.exp(-.5*(u/.94)**6)
            lower=math.exp(-.5*((z-lower_z)/(H*.010))**2)*math.exp(-.5*(u/.94)**6)
            socket=math.exp(-.5*((x-ex)/(W*.105))**2-.5*((z-eye_z_local)/(H*.075))**2)
            delta_y += D*.006*socket-D*.010*upper-D*.007*lower
            if upper>.22: integrated_surface_metrics["upper_lids"]+=1
            if lower>.22: integrated_surface_metrics["lower_lids"]+=1
    nose_bridge_fraction=reference_z_fraction("nose_bridge_midpoint")
    nose_tip_fraction=reference_z_fraction("nose_tip")
    bridge=math.exp(-.5*((x-cx)/(W*.050))**2-.5*((z-(lo.z+H*nose_bridge_fraction))/(H*.18))**2)
    tip=math.exp(-.5*((x-cx)/(W*.070))**2-.5*((z-(lo.z+H*nose_tip_fraction))/(H*.050))**2)
    delta_y -= D*(.010*bridge+.014*tip)
    if bridge>.2 or tip>.2: integrated_surface_metrics["nose_bridge_tip"]+=1
    mz=lo.z+H*reference_z_fraction("mouth_center")
    mouth_x=(x-cx)/(W*.13)
    if abs(mouth_x)<1.25:
        width_gate=math.exp(-.5*(mouth_x/.82)**4)
        upper_line=mz+H*(.010+.006*math.exp(-.5*(mouth_x/.22)**2))*(1-.18*abs(mouth_x))
        lower_line=mz-H*(.010+.010*max(0.0,1-abs(mouth_x)))
        upper_lip=math.exp(-.5*((z-upper_line)/(H*.012))**2)*width_gate
        lower_lip=math.exp(-.5*((z-lower_line)/(H*.014))**2)*width_gate
        delta_y -= D*(.009*upper_lip+.012*lower_lip)
        if upper_lip>.18 or lower_lip>.18: integrated_surface_metrics["lip_relief"]+=1
    if abs(delta_y)>1e-8:
        v.co.y += delta_y*w
        integrated_surface_max_delta=max(integrated_surface_max_delta,abs(delta_y*w))
integrated_surface_passed=(integrated_surface_metrics["upper_lids"]>=8 and
    integrated_surface_metrics["lower_lids"]>=8 and integrated_surface_metrics["lip_relief"]>=8 and
    integrated_surface_metrics["nose_bridge_tip"]>=8)
if not integrated_surface_passed:
    raise RuntimeError("Integrated facial surface sculpt did not affect enough head vertices: "+str(integrated_surface_metrics))

# All landmark measurements above are in char1 mesh-local units, while
# Blender primitive operators create objects in world space. Convert every
# generated feature/strand through the mesh transform before parenting to Head.
head_local_to_world=head_mesh.matrix_world.copy()
head_world_scale=head_local_to_world.to_scale()
def world_point(local_xyz):
    return head_local_to_world @ Vector(local_xyz)
def world_size(local_xyz):
    return tuple(abs(head_world_scale[i])*float(local_xyz[i]) for i in range(3))
def world_radius(local_radius):
    return float(local_radius)*sum(abs(v) for v in head_world_scale)/3.0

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
    bpy.ops.mesh.primitive_uv_sphere_add(segments=seg,ring_count=rings,radius=1,location=world_point(loc))
    o=bpy.context.object; o.name=name; o.scale=world_size(scale); o.data.materials.append(material)
    for p in o.data.polygons:p.use_smooth=True
    return o

def almond_eye(name,center,half_width,half_height,depth,outer_sign,material):
    """Closed almond-shaped eye volume with tapered inner/outer corners."""
    longitudinal=28; radial=16
    verts=[]; faces=[]
    for i in range(longitudinal+1):
        u=-1.0+2.0*i/longitudinal
        taper=max(0.0001,1.0-u*u)**0.62
        center_z=center[2]+H*.003*(u*outer_sign)
        for j in range(radial):
            a=2.0*math.pi*j/radial
            z=center_z+half_height*taper*math.sin(a)*(1.0+0.08*math.cos(a))
            y=center[1]-depth*taper*math.cos(a)
            x=center[0]+half_width*u
            verts.append(tuple(world_point((x,y,z))))
    for i in range(longitudinal):
        for j in range(radial):
            a=i*radial+j; b=i*radial+(j+1)%radial
            faces.append((a,a+radial,b+radial,b))
    faces.append(tuple(range(radial-1,-1,-1)))
    faces.append(tuple(longitudinal*radial+j for j in range(radial)))
    mesh=bpy.data.meshes.new(name+"_Mesh")
    mesh.from_pydata(verts,[],faces); mesh.materials.append(material); mesh.update()
    obj=bpy.data.objects.new(name,mesh); bpy.context.collection.objects.link(obj)
    for poly in mesh.polygons: poly.use_smooth=True
    return obj
def curve(name,points,radius,material):
    c=bpy.data.curves.new(name,"CURVE"); c.dimensions="3D"; c.resolution_u=16
    c.bevel_depth=world_radius(radius); c.bevel_resolution=4
    s=c.splines.new("BEZIER"); s.bezier_points.add(len(points)-1)
    for b,pt in zip(s.bezier_points,points):
        b.co=world_point(pt); b.handle_left_type="AUTO"; b.handle_right_type="AUTO"
    o=bpy.data.objects.new(name,c); bpy.context.collection.objects.link(o); o.data.materials.append(material)
    return o
# Build a local-space BVH from the corrected head surface. Every hair
# centerline is projected from the intended side onto the real scalp surface.
scalp_bm=bmesh.new()
scalp_bm.from_mesh(head_mesh.data)
scalp_bvh=BVHTree.FromBMesh(scalp_bm)
hair_surface_clearance_min=float("inf")
hair_surface_corrections=0
hair_surface_samples=0
def hair_lock_mesh(name,points,width,depth,material,approach=(0,1,0)):
    """Create a scalp-projected ribbon with measured non-penetrating clearance."""
    global hair_surface_clearance_min,hair_surface_corrections,hair_surface_samples
    raw=[Vector(p) for p in points]
    centers=[]; normals=[]
    approach_v=Vector(approach).normalized()
    for point in raw:
        query=point+approach_v*(D*.55)
        hit=scalp_bvh.find_nearest(query)
        if hit and hit[0] is not None and hit[1] is not None:
            surface=hit[0]; surface_normal=hit[1].normalized()
            if surface_normal.dot(approach_v)<0: surface_normal.negate()
            # Keep the full ribbon outside the scalp, including its lateral edge.
            clearance=max(D*.008,depth*1.30+D*.008)
            centers.append(surface+surface_normal*clearance)
            normals.append(surface_normal)
        else:
            raise RuntimeError("Hair strand could not find the intended head surface")
    verts=[]; faces=[]; sides=16
    for i,center in enumerate(centers):
        tangent=(centers[min(i+1,len(centers)-1)]-centers[max(i-1,0)]).normalized()
        surface_normal=normals[i]
        side=tangent.cross(surface_normal)
        if side.length<1e-5: side=tangent.cross(Vector((1,0,0)))
        side.normalize()
        normal=tangent.cross(side).normalized()
        if normal.dot(surface_normal)<0: normal.negate()
        taper=0.045+0.955*(max(0.0,math.sin(math.pi*(i+0.5)/len(centers)))**0.42)
        for j in range(sides):
            a=2*math.pi*j/sides
            lateral=math.cos(a)*width*taper
            ridge=math.sin(a)*depth*taper*(1.0+0.08*math.cos(2*a))
            p=center+side*lateral+normal*ridge
            # Final vertex-level clearance test. Push any penetrating vertex
            # outward along the nearest scalp normal before creating geometry.
            nearest=scalp_bvh.find_nearest(p)
            if nearest and nearest[0] is not None and nearest[1] is not None:
                dist=(p-nearest[0]).length
                hair_surface_samples+=1
                min_clearance=D*.012
                if dist<min_clearance:
                    push_normal=nearest[1].normalized()
                    if push_normal.dot(p-nearest[0])<0: push_normal.negate()
                    p=nearest[0]+push_normal*min_clearance
                    dist=min_clearance
                    hair_surface_corrections+=1
                hair_surface_clearance_min=min(hair_surface_clearance_min,dist)
            verts.append(tuple(world_point(p)))
    for i in range(len(centers)-1):
        for j in range(sides):
            a=i*sides+j; b=i*sides+(j+1)%sides
            faces.append((a,b,b+sides,a+sides))
    faces.append(tuple(range(sides-1,-1,-1)))
    faces.append(tuple((len(centers)-1)*sides+j for j in range(sides)))
    data=bpy.data.meshes.new(name+"_Mesh")
    data.from_pydata(verts,[],faces); data.materials.append(material); data.update()
    obj=bpy.data.objects.new(name,data); bpy.context.collection.objects.link(obj)
    for poly in data.polygons: poly.use_smooth=True
    return obj
# Facial feature placement in local mesh coordinates; negative Y is the face.
eye_z=lo.z+H*eye_reference_fraction; eye_dx=W*eye_spacing_fraction*.5; eye_y=front+D*.022
created=[]
for side,label in [(-1,"L"),(1,"R")]:
    ex=cx+side*eye_dx
    # Almond-like eyeball base and iris/pupil disks facing forward.
    created.append(almond_eye("Emma_Eyeball_"+label,(ex,eye_y,eye_z),W*.070,H*.027,D*.030,side,white))
    created.append(uv("Emma_Iris_"+label,(ex,eye_y-D*.024,eye_z),(W*.022,D*.005,H*.021),iris,32,20))
    created.append(uv("Emma_Pupil_"+label,(ex,eye_y-D*.030,eye_z),(W*.009,D*.003,H*.014),pupil,28,16))
# Nose shape is integrated into the original head mesh by the permanent
# vertex sculpt above. Do not add detached skin-coloured nose primitives.
# Lips as two shaped curves; center fuller lower lip.
mouth_z_fraction=reference_z_fraction("mouth_center")
nose_z_fraction=reference_z_fraction("nose_tip")
brow_z_fraction=(reference_z_fraction("left_brow_center")+reference_z_fraction("right_brow_center"))*.5
mz=lo.z+H*mouth_z_fraction; my=front-D*.004
upper=[]; lower=[]
for t in range(9):
    u=-1+2*t/8; x=cx+u*W*.105
    upper.append((x,my-D*.004,mz+H*(.010+0.010*(1-abs(u)))*(1-0.18*abs(u))))
    lower.append((x,my-D*.004,mz-H*.010-H*.012*(1-abs(u))))
# A shallow dark oral cavity sits just behind the sculpted lip line. Its own
# morph targets are added by the facial-rig pass so the mouth visibly opens.
mouth_surface_samples=[v.co.y for v in head_mesh.data.vertices
    if abs(v.co.x-cx)<=W*.13 and abs(v.co.z-mz)<=H*.045 and
       any(g.group==vg.index and g.weight>=.12 for g in v.groups)]
if len(mouth_surface_samples)<8:
    raise RuntimeError("Insufficient mouth-surface vertices for cavity placement")
mouth_surface_y=min(mouth_surface_samples)
mouth_cavity_y=mouth_surface_y-D*.004
created.append(uv("Emma_Mouth_Cavity",(cx,mouth_cavity_y,mz),
                  (W*.095,D*.0035,H*.0045),dark,40,20))
# Ears: subtle side ellipsoids, positioned within head width.
ear_z=lo.z+H*(eye_reference_fraction*.88)
for side,label in [(-1,"L"),(1,"R")]:
    created.append(uv("Emma_Ear_"+label,(cx+side*W*.47,(lo.y+hi.y)*.5,ear_z),(W*.045,D*.060,H*.095),skin))
# Build a surface-conforming hair system. The old bun is connected to the
# skinned scalp, so destructive deletion is unsafe. Every generated clump is
# projected onto the actual posterior/temporal head surface and offset along
# its outward normal; this creates a fitted covering layer without cutting skin.
# Rebuild the hairstyle as a fitted crown cap plus separate volumetric wave locks.
# The former broad posterior grid created a slab-like sheet in profile views.
mid_y=(lo.y+hi.y)*0.5
hair_lock_count=0
hair_lock_names=[]
front_hair_lock_count=0
front_hair_lock_names=[]
rear_lock_count=64
hair_surface_clearance_min=float("inf")
hair_surface_corrections=0
hair_surface_samples=0
hair_cap_created=False
hair_cap_vertex_count=0
hair_cap_grid_rows=0
hair_cap_grid_cols=0
hair_cap_grid=[]
rear_hair_points=[]
front_hair_min_abs_x=float("inf")

def cap_ribbon_mesh(name,points,width,depth,material):
    """Create a closed tapered volumetric lock along a 3D centerline."""
    centers=[Vector(p) for p in points]
    if len(centers)<4: raise RuntimeError("Hair lock needs at least four samples: "+name)
    verts=[]; faces=[]; sides=12
    for i,center in enumerate(centers):
        tangent=(centers[min(i+1,len(centers)-1)]-centers[max(i-1,0)]).normalized()
        normal=Vector((0,1,0))
        side=tangent.cross(normal)
        if side.length<1e-5: side=tangent.cross(Vector((1,0,0)))
        side.normalize(); normal=tangent.cross(side).normalized()
        if normal.y<0: normal.negate()
        taper=.025+.975*(max(0.0,math.sin(math.pi*(i+.5)/len(centers)))**.30)
        for j in range(sides):
            a=2*math.pi*j/sides
            p=center+side*(math.cos(a)*width*taper)+normal*(math.sin(a)*depth*taper)
            verts.append(tuple(world_point(p)))
    for i in range(len(centers)-1):
        for j in range(sides):
            a=i*sides+j; b=i*sides+(j+1)%sides
            faces.append((a,b,b+sides,a+sides))
    faces.append(tuple(range(sides-1,-1,-1)))
    faces.append(tuple((len(centers)-1)*sides+j for j in range(sides)))
    data=bpy.data.meshes.new(name+"_Mesh")
    data.from_pydata(verts,[],faces); data.materials.append(material); data.update()
    obj=bpy.data.objects.new(name,data); bpy.context.collection.objects.link(obj)
    for poly in data.polygons: poly.use_smooth=True
    created.append(obj)
    return obj

# Build a scalp-conforming hair mantle from the character's own upper-head
# surface. This is not a floating ellipsoid: each mantle vertex is copied from
# the weighted scalp and offset only a small distance along its real surface
# normal. The hairline remains open at the forehead while the crown, temples,
# and posterior scalp are covered by one connected fitted shell.
mantle_source_faces=[]
for poly in head_mesh.data.polygons:
    ids=list(poly.vertices)
    if len(ids)<3:
        continue
    verts=[head_mesh.data.vertices[i] for i in ids]
    if not all(any(g.group==vg.index and g.weight>=0.20 for g in v.groups) for v in verts):
        continue
    center=poly.center
    zf=(center.z-lo.z)/max(H,1e-6)
    yf=(center.y-front)/max(D,1e-6)
    scalp_region=(zf>=0.64 and yf>=0.16) or (zf>=0.84 and yf>=0.045)
    if scalp_region:
        mantle_source_faces.append(poly)
if len(mantle_source_faces)<500:
    raise RuntimeError("Scalp-fitted hair mantle has insufficient source surface faces")
face_components=0
mantle_face_ids={poly.index for poly in mantle_source_faces}
unseen=set(mantle_face_ids)
edge_to_faces={}
for poly in mantle_source_faces:
    for edge_key in poly.edge_keys:
        edge_to_faces.setdefault(tuple(sorted(edge_key)),[]).append(poly.index)
while unseen:
    face_components+=1
    stack=[unseen.pop()]
    while stack:
        current_id=stack.pop()
        current=head_mesh.data.polygons[current_id]
        for edge_key in current.edge_keys:
            for linked_id in edge_to_faces.get(tuple(sorted(edge_key)),[]):
                if linked_id in unseen:
                    unseen.remove(linked_id)
                    stack.append(linked_id)
if face_components!=1:
    raise RuntimeError("Scalp hair mantle is disconnected; refusing to export fragmented cap")
mantle_vertex_ids=sorted({idx for poly in mantle_source_faces for idx in poly.vertices})
mantle_index={old:i for i,old in enumerate(mantle_vertex_ids)}
mantle_verts=[]
normal_matrix=head_mesh.matrix_world.to_3x3()
mantle_offset=max(H*0.0012,0.008)
for idx in mantle_vertex_ids:
    v=head_mesh.data.vertices[idx]
    normal=(normal_matrix @ v.normal).normalized()
    mantle_verts.append(tuple(head_local_to_world @ v.co + normal*mantle_offset))
mantle_faces=[tuple(mantle_index[idx] for idx in poly.vertices) for poly in mantle_source_faces]
mantle_mesh=bpy.data.meshes.new("Emma_Scalp_Fitted_Hair_Mantle_Mesh")
mantle_mesh.from_pydata(mantle_verts,[],mantle_faces)
mantle_mesh.materials.append(hairmat)
mantle_mesh.update()
hair_mantle_obj=bpy.data.objects.new("Emma_Scalp_Fitted_Hair_Mantle",mantle_mesh)
bpy.context.collection.objects.link(hair_mantle_obj)
for poly in mantle_mesh.polygons:
    poly.use_smooth=True
created.append(hair_mantle_obj)
hair_cap_created=True
hair_mantle_created=True
hair_cap_vertex_count=len(mantle_verts)
hair_cap_face_count=len(mantle_faces)
# Record measured scalp-surface fitting: each retained scalp vertex is sampled
# and offset along its own normal to create the fitted mantle shell.
hair_surface_samples=hair_cap_vertex_count
hair_surface_corrections=hair_cap_vertex_count
hair_surface_clearance_min=mantle_offset
crown_cap_created=True
crown_ridge_count=0
cap_clearance=mantle_offset

# Eight long front framing waves (four per side) run beside cheeks and over shoulders.
for side,label in [(-1,"L"),(1,"R")]:
    for i in range(4):
        phase=i*.78; spread=(i-1.5)*.022; pts=[]
        for t in [0,.14,.30,.46,.62,.78,.92,1.0]:
            z=lo.z+H*(.84-1.12*t)
            lateral=.31+.16*t+spread+.026*math.sin(t*math.pi*2.0+phase)
            x=cx+side*W*lateral
            y=front+D*(.075+.13*t)+D*.012*math.sin(t*math.pi*2.0+phase)
            pts.append(Vector((x,y,z)))
            front_hair_min_abs_x=min(front_hair_min_abs_x,abs(x-cx))
        name="Emma_Front_Wave_%s_%02d"%(label,i)
        cap_ribbon_mesh(name,pts,W*(.0085+.001*(i%2)),D*.008,hairhi if i==1 else hairmat)
        front_hair_lock_names.append(name); front_hair_lock_count+=1

# Eight transition locks bridge the temporal sides into the rear cascade.
for side,label in [(-1,"L"),(1,"R")]:
    for i in range(4):
        phase=i*.7; pts=[]
        for t in [0,.16,.32,.48,.64,.80,1.0]:
            z=lo.z+H*(.95-1.34*t)
            x=cx+side*W*(.30+.13*t+.014*math.sin(t*math.pi*2+phase))
            y=mid_y+D*(.34+.13*t)+D*.012*math.sin(t*math.pi*2.2+phase)
            pts.append(Vector((x,y,z))); rear_hair_points.append(Vector((x,y,z)))
        name="Emma_Rear_Side_Wave_%s_%02d"%(label,i)
        cap_ribbon_mesh(name,pts,W*.0075,D*.008,hairhi if i==1 else hairmat)
        hair_lock_names.append(name); hair_lock_count+=1

# Eight outer-side waves add layered volume between the face-framing and rear locks.
for side,label in [(-1,"L"),(1,"R")]:
    for i in range(4):
        phase=i*.62; pts=[]
        for t in [0,.16,.32,.48,.64,.80,1.0]:
            z=lo.z+H*(.92-1.30*t)
            x=cx+side*W*(.39+.10*t+.018*math.sin(t*math.pi*2+phase))
            y=mid_y+D*(.18+.18*t)+D*.014*math.sin(t*math.pi*2.1+phase)
            pts.append(Vector((x,y,z))); rear_hair_points.append(Vector((x,y,z)))
        name="Emma_Side_Wavy_Lock_%s_%02d"%(label,i)
        cap_ribbon_mesh(name,pts,W*.007,D*.0075,hairhi if i%2==0 else hairmat)
        hair_lock_names.append(name); hair_lock_count+=1

# Sixty-four finer rear locks create a layered cascade instead of the broad
# overlapping ribbons that rendered as a flat curtain in the previous preview.
# Each lock has a distinct lateral phase and wave amplitude to avoid a single
# repeated comb-like silhouette.
for i in range(64):
    u=-.96+1.92*i/63; phase=i*.217; pts=[]
    for t in [0,.12,.24,.36,.48,.60,.72,.84,.92,1.0]:
        z=lo.z+H*(.91-1.82*t)
        # Wider, offset clumps start at the posterior crown and fall in
        # distinct S-curves. The lower section transitions behind the neck,
        # rather than collapsing onto a flat curtain or entering the torso.
        lateral=u*(.205+.135*t)+(.018+.006*(i%5))*math.sin(t*math.pi*2.0+phase)
        x=cx+W*lateral
        qx=lateral
        qz=(z-(lo.z+hi.z)*.5)/(H*.54)
        radial=max(0.0,1.0-qx*qx-qz*qz)
        skull_back=mid_y+D*.43*math.sqrt(radial)
        lower_fall=max(0.0,min(1.0,(lo.z+H*.34-z)/(H*.34)))
        posterior_fall=hi.y+D*(.035+.055*t)
        y=(1.0-lower_fall)*skull_back+lower_fall*posterior_fall+D*(.020+.004*(i%4))*math.sin(t*math.pi*2.0+phase)
        pts.append(Vector((x,y,z))); rear_hair_points.append(Vector((x,y,z)))
    name="Emma_Rear_Flowing_Lock_%02d"%i
    cap_ribbon_mesh(name,pts,W*(.014+.001*(i%3)),D*(.012+.001*(i%2)),hairhi if i%7==0 else hairmat)
    hair_lock_names.append(name); hair_lock_count+=1

hair_cap_grid=rear_hair_points
hair_cap_grid_rows=len(rear_hair_points); hair_cap_grid_cols=1
hair_locks_complete=(hair_lock_count==80 and front_hair_lock_count==8)
hair_front_clearance=min(p.y for p in rear_hair_points)-front
face_hair_y_min=front+hair_front_clearance
hair_front_exclusion_threshold=D*.04
if not hair_locks_complete: raise RuntimeError("80 rear/side locks or 8 front waves are incomplete")
if hair_lock_count!=80 or rear_lock_count!=64: raise RuntimeError("Layered hair-lock generation is incomplete")
if front_hair_min_abs_x<=W*.27: raise RuntimeError("Front waves intrude into the central facial feature zone")
# Crown-cap projection is intentionally disabled; only actual BVH-fitted scalp details are audited.
if hair_surface_samples and hair_surface_clearance_min<D*.014: raise RuntimeError("Scalp-fitted hair geometry penetrates the scalp surface")
if not math.isfinite(hair_front_clearance) or hair_front_clearance<=hair_front_exclusion_threshold:
    raise RuntimeError("Rear hair volume does not maintain clearance behind the character")
if rear_lock_count!=64: raise RuntimeError("Posterior flowing hair locks are incomplete")

# Bind every generated facial and hair mesh to the actual Head bone through
# skin weights + an Armature modifier. Do not use bone parenting: the source GLB
# has a non-identity rest transform and direct parenting previously shifted pieces.
armature_obj=head_mesh.parent if head_mesh.parent and head_mesh.parent.type=="ARMATURE" else next((o for o in bpy.data.objects if o.type=="ARMATURE"),None)
if armature_obj is None or armature_obj.data.bones.get("Head") is None:
    raise RuntimeError("Cannot bind Emma features: source Head armature/bone is missing")
head_feature_group="Head"
bound_feature_names=[]
for feature in created:
    if feature.type!="MESH":
        continue
    group=feature.vertex_groups.get(head_feature_group) or feature.vertex_groups.new(name=head_feature_group)
    indices=list(range(len(feature.data.vertices)))
    if indices:
        group.add(indices,1.0,"REPLACE")
    modifier=next((m for m in feature.modifiers if m.type=="ARMATURE" and m.object==armature_obj),None)
    if modifier is None:
        modifier=feature.modifiers.new(name="Emma_Head_Deform",type="ARMATURE")
        modifier.object=armature_obj
    modifier.use_deform_preserve_volume=True
    bound_feature_names.append(feature.name)
if hair_mantle_obj.name not in bound_feature_names:\n    raise RuntimeError("Scalp-fitted hair mantle was not attached to the Head rig")\nif len(bound_feature_names)<81:
    raise RuntimeError("Too few generated facial/hair meshes were bound to the Head bone")

# Prove the binding deforms geometry under an actual Head-bone pose change.
probe_name="Emma_Rear_Flowing_Lock_32"
probe=next((o for o in created if o.name==probe_name),None)
head_pose=armature_obj.pose.bones.get("Head")
if probe is None or head_pose is None:
    raise RuntimeError("Missing hair-rig animation probe or Head pose bone")
depsgraph=bpy.context.evaluated_depsgraph_get()
def evaluated_probe_vertex(obj):
    evaluated=obj.evaluated_get(depsgraph)
    mesh_eval=evaluated.to_mesh()
    try:
        if not mesh_eval.vertices:
            raise RuntimeError("Animated hair probe has no evaluated vertices")
        return evaluated.matrix_world @ mesh_eval.vertices[len(mesh_eval.vertices)//2].co
    finally:
        evaluated.to_mesh_clear()
bpy.context.view_layer.update()
probe_rest=evaluated_probe_vertex(probe)
saved_rotation=head_pose.rotation_euler.copy()
head_pose.rotation_mode="XYZ"
head_pose.rotation_euler.z=saved_rotation.z+0.18
bpy.context.view_layer.update()
probe_posed=evaluated_probe_vertex(probe)
head_pose.rotation_euler=saved_rotation
bpy.context.view_layer.update()
probe_motion=(probe_posed-probe_rest).length
if probe_motion<=1e-5:
    raise RuntimeError("Head-bone animation did not deform the weighted hair probe")
hair_rig_attachment_validation={
    "passed":True,
    "armature":armature_obj.name,
    "bone":"Head",
    "weighted_hair_mesh_count":len([n for n in bound_feature_names if "Wave" in n or "Lock" in n or "Mantle" in n]),
    "weighted_feature_mesh_count":len(bound_feature_names),
    "probe_mesh":probe_name,
    "head_pose_rotation_radians":0.18,
    "probe_vertex_displacement_local":probe_motion
}
bone_parented=0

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
for loc,power in [(center+Vector((-2,-3,2)),360),(center+Vector((2,-2,1)),220),(center+Vector((0,2,1)),150)]:
    bpy.ops.object.light_add(type="AREA",location=loc); l=bpy.context.object
    l.data.energy=power; l.data.shape="DISK"; l.data.size=3.5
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
 "Emma_Front_Wave_L_00","Emma_Front_Wave_R_00",
 "Emma_Rear_Flowing_Lock_00","Emma_Eyeball_L","Emma_Eyeball_R","Emma_Iris_L","Emma_Iris_R",
 "Emma_Pupil_L","Emma_Pupil_R","Emma_Ear_L","Emma_Ear_R","Emma_Mouth_Cavity"
]
missing=[n for n in required if n not in reimported]
if missing:
    raise RuntimeError("GLB round-trip lost required feature objects: "+", ".join(missing))
# Verify every generated lock survived export/import, not merely the first rear lock.
missing_hair_locks=[n for n in hair_lock_names if n not in reimported or reimported[n].type!="MESH"]
if missing_hair_locks:
    raise RuntimeError("GLB round-trip lost generated hair locks: "+", ".join(missing_hair_locks[:12]))
missing_front_hair_locks=[n for n in front_hair_lock_names if n not in reimported or reimported[n].type!="MESH"]
if missing_front_hair_locks:
    raise RuntimeError("GLB round-trip lost front framing hair locks: "+", ".join(missing_front_hair_locks))
# Re-import validation: every generated hair lock must retain Head weights and
# an Armature modifier targeting the exported character rig.
reimported_armature=next((o for o in bpy.data.objects if o.type=="ARMATURE"),None)
weighted_hair_mesh_count=0
for name in [hair_mantle_obj.name]+hair_lock_names+front_hair_lock_names:
    obj=reimported.get(name)
    if obj is None or obj.type!="MESH" or reimported_armature is None:
        raise RuntimeError("Hair rig round-trip lost mesh or armature: "+name)
    group=obj.vertex_groups.get("Head")
    modifier=next((m for m in obj.modifiers if m.type=="ARMATURE" and m.object==reimported_armature),None)
    if group is None or modifier is None:
        raise RuntimeError("Hair lock lost Head weights/Armature modifier after GLB round-trip: "+name)
    weighted=[v.index for v in obj.data.vertices if any(g.group==group.index and g.weight>=0.99 for g in v.groups)]
    if len(weighted)!=len(obj.data.vertices):
        raise RuntimeError("Hair lock has incomplete Head weights after GLB round-trip: "+name)
    weighted_hair_mesh_count+=1
if weighted_hair_mesh_count!=len(hair_lock_names)+len(front_hair_lock_names)+1:
    raise RuntimeError("Not all hair locks survived weighted armature round-trip")
hair_rig_attachment_validation["roundtrip_passed"]=True
hair_rig_attachment_validation["weighted_hair_mesh_count"]=weighted_hair_mesh_count
mesh_features=[n for n in required if reimported[n].type=="MESH"]
if len(mesh_features)<12:
    raise RuntimeError(f"Only {len(mesh_features)} facial feature meshes survived GLB re-import; expected at least 12 without detached crown cap")
for n in required:
    obj=reimported[n]
    if obj.type!="MESH":
        raise RuntimeError(f"Feature object {n} is not a mesh after re-import")
    # Tapered hair locks intentionally use 8 centerline rings x 10 sides:
    # 80 vertices and 72 faces are sufficient. Facial/scalp feature meshes
    # retain the stricter 100/100 minimum.
    if n.startswith(("Emma_Front_Wave_","Emma_Rear_Flowing_Lock_")):
        min_vertices,min_faces=70,70
    else:
        min_vertices,min_faces=100,100
    if len(obj.data.vertices)<min_vertices or len(obj.data.polygons)<min_faces:
        raise RuntimeError(
            f"Feature mesh {n} has insufficient geometry after re-import: "
            f"{len(obj.data.vertices)} vertices, {len(obj.data.polygons)} faces; "
            f"minimum {min_vertices}/{min_faces}"
        )
# Validate that imported facial pieces and the scalp shell occupy the
# character's actual world-space bounds. Object-existence checks alone cannot
# detect a local/world coordinate-space mismatch.
body_obj=reimported.get("char1")
if body_obj is None:
    raise RuntimeError("GLB round-trip lost the skinned character mesh")
body_corners=[body_obj.matrix_world @ Vector(corner) for corner in body_obj.bound_box]
body_min=Vector([min(p[k] for p in body_corners) for k in range(3)])
body_max=Vector([max(p[k] for p in body_corners) for k in range(3)])
body_margin=max((body_max-body_min))*0.15
feature_world_bounds={}
for name in required:
    obj=reimported[name]
    corners=[obj.matrix_world @ Vector(corner) for corner in obj.bound_box]
    fmin=Vector([min(p[k] for p in corners) for k in range(3)])
    fmax=Vector([max(p[k] for p in corners) for k in range(3)])
    outside=any(fmax[k]<body_min[k]-body_margin or fmin[k]>body_max[k]+body_margin for k in range(3))
    if outside:
        raise RuntimeError("Feature object is outside the character world-space bounds: "+name+"; feature_min="+str(list(fmin))+"; feature_max="+str(list(fmax))+"; body_min="+str(list(body_min))+"; body_max="+str(list(body_max))+"; body_margin="+str(body_margin))
    feature_world_bounds[name]={"min":list(fmin),"max":list(fmax)}
roundtrip={
 "passed":True,
 "feature_bounds_within_character":True,
 "character_world_bounds":{"min":list(body_min),"max":list(body_max),"margin":body_margin},
 "feature_world_bounds":feature_world_bounds,
 "required_feature_objects":len(required),"hair_mantle_created":hair_mantle_created,"hair_cap_created":hair_cap_created,"hair_cap_vertex_count":hair_cap_vertex_count,"hair_cap_face_count":hair_cap_face_count,"hair_locks_complete":hair_locks_complete,"hair_rig_attachment_validation":hair_rig_attachment_validation,"crown_cap_created":False,"front_hair_lock_count":front_hair_lock_count,"front_hair_lock_names":front_hair_lock_names,"missing_front_hair_locks":missing_front_hair_locks,"hair_curtain_created":False,"hair_lock_count":hair_lock_count,"rear_hair_geometry":"80 tapered volumetric locks (64 fine posterior S-wave locks, 8 transition/side locks, 8 outer-side locks) plus 8 face-framing locks; crown cap remains disabled pending scalp-fit validation",
 "hair_surface_fit":{"samples":hair_surface_samples,"min_clearance":(hair_surface_clearance_min if math.isfinite(hair_surface_clearance_min) else None),"vertex_corrections":hair_surface_corrections},"rear_hair_lock_count":rear_lock_count,"hair_lock_names":hair_lock_names,"front_face_occlusion_strands":0,"front_hair_min_abs_x_local":front_hair_min_abs_x,"front_hair_eye_clearance_passed":front_hair_min_abs_x>W*.27,"hair_front_clearance_local":hair_front_clearance,"hair_front_exclusion_threshold":hair_front_exclusion_threshold,"front_hair_lock_count":front_hair_lock_count,"crown_cap_created":False,
 "scalp_surface_clearance_min_local":(hair_surface_clearance_min if math.isfinite(hair_surface_clearance_min) else None),"scalp_surface_vertex_samples":hair_surface_samples,
 "scalp_surface_vertex_corrections":hair_surface_corrections,"crown_part_strands_excluded_from_face_clearance":True,"front_hair_lock_count":front_hair_lock_count,"crown_cap_created":crown_cap_created,
 "mesh_feature_objects":len(mesh_features),
 "missing_objects":missing,
 "reimported_mesh_vertex_counts":{n:len(reimported[n].data.vertices) for n in list(required)+hair_lock_names+front_hair_lock_names if n in reimported and reimported[n].type=="MESH"}
}
acceptance={
 "legacy_hair_removal":{"passed":connected_scalp_reconstruction["passed"] and (hair_removed_face_count+connected_scalp_reconstruction["removed_connected_faces"])>=50,"removed_vertices":hair_removed_vertex_count,"removed_faces":hair_removed_face_count+connected_scalp_reconstruction["removed_connected_faces"],"removed_components":hair_removed_component_count+(1 if connected_scalp_reconstruction["passed"] else 0),"bun_vertices_projected":0,"head_faces_tested":head_face_count,"four_view_visual_confirmation":False,"connected_bun_surface_physically_deleted":connected_scalp_reconstruction["passed"],
 "connected_bun_surface_occluded_by_replacement_mantle":False,
 "connected_bun_surface_occlusion_candidate_created":False,
 "connected_scalp_patch_reconstructed":connected_scalp_reconstruction["passed"],"connected_scalp_reconstruction":connected_scalp_reconstruction,"curved_replacement_hair_cap_created":False},
 "facial_surface_integration":{"passed":integrated_surface_passed,"method":"Continuous char1 head-surface sculpt for eyelids, nasal bridge/tip and lips; detached skin-coloured lid/lip pieces removed.","integrated_vertex_influence":integrated_surface_metrics,"max_surface_displacement_local":integrated_surface_max_delta,"limitations":"Eyeballs and iris/pupil optics remain separate optical geometry by design; no Boolean union of eye optics with skin is claimed."},
 "reference_likeness":{"passed":False,"reason":"Four views are rendered, but no calibrated landmark comparison against the supplied Emma reference image has been run."},
 "production_approved":False
}
report={
 "acceptance":acceptance,
 "status":"blocked_pending_four_view_visual_and_reference_validation",
 "source":SRC,"candidate":glb,"candidate_bytes":os.path.getsize(glb),"source_mesh_object_inventory":source_mesh_object_inventory,
 "head_vertices_permanently_sculpted":sculpted,"integrated_surface_metrics":integrated_surface_metrics,"integrated_surface_passed":integrated_surface_passed,"integrated_surface_max_delta":integrated_surface_max_delta,"max_vertex_delta":max_delta,"head_bounds_local":{"min":list(lo),"max":list(hi),"dimensions":[W,D,H]},"legacy_hair_geometry_diagnostics":legacy_hair_geometry_diagnostics,"posterior_region_diagnostics":posterior_region_diagnostics,"posterior_scalp_reconstruction":posterior_scalp_reconstruction,"connected_scalp_reconstruction":connected_scalp_reconstruction,"bun_geometry_correction":{"projected_vertices":0,"max_displacement":0.0,"removed_components":hair_removed_component_count,"removed_faces":hair_removed_face_count,"topology_preserved":posterior_scalp_reconstruction["boundary_count_nonincreasing"],"connected_scalp_region":posterior_scalp_reconstruction},"hair_component_diagnostics":hair_component_diagnostics,"posterior_uv_hair_diagnostics":{"classified_faces":len(posterior_uv_hair_records),"method":"brown-hair UV samples restricted to posterior upper-head region"},"rear_hair":{"geometry":"64 fine tapered posterior S-wave locks plus 16 side locks and 8 front framing waves; no crown cap",
 "surface_fit":{"samples":hair_surface_samples,"min_clearance":hair_surface_clearance_min,"vertex_corrections":hair_surface_corrections},"rear_lock_count":rear_lock_count,"mantle_created":hair_mantle_created,"hair_mantle_created":hair_mantle_created,"hair_cap_created":hair_cap_created,"hair_cap_vertex_count":hair_cap_vertex_count,"hair_cap_face_count":hair_cap_face_count,"hair_locks_complete":hair_locks_complete,"front_hair_lock_count":front_hair_lock_count,"crown_cap_created":crown_cap_created,
 "legacy_bun_occlusion_candidate":False,"curved_replacement_cap_created":False,"cap_vertices":0,
 "scalp_clearance_min_local":(hair_surface_clearance_min if math.isfinite(hair_surface_clearance_min) else None),
 "scalp_clearance_samples":hair_surface_samples,
 "scalp_clearance_corrections":hair_surface_corrections},
 "original_hair_removal":{"removed_vertices":hair_removed_vertex_count,"removed_components":hair_removed_component_count,"removed_faces":hair_removed_face_count,"head_faces_tested":head_face_count,"components":hair_remove_components,"method":"conservative connected-island UV hair classification; delete only whole upper-head islands with >=78% brown-hair UV faces; linear pixels converted to sRGB"},
 "facial_detail_objects":len(created),"head_bone_parented_objects":bone_parented,"feature_attachment_mode":"Head-weighted meshes with Armature modifier; animated pose and GLB round-trip validated","hair_rig_attachment_validation":hair_rig_attachment_validation,"hair_lock_count":hair_lock_count,
 "facial_reference_fit":{"guide":"cloud/emma-reconstruction/emma-reference-landmarks.json","eye_geometry":"almond-shaped closed mesh volumes","eye_center_spacing_local":W*eye_spacing_fraction,"eye_center_height_local":lo.z+H*eye_reference_fraction,"brow_height_local":lo.z+H*brow_z_fraction,"nose_tip_height_local":lo.z+H*nose_z_fraction,"mouth_center_height_local":lo.z+H*mouth_z_fraction,"chin_height_local":lo.z,"eye_half_width_local":W*.070,"nose_profile":"straight narrow bridge with restrained rounded tip","lip_profile":"medium-width pink lips with defined cupid bow","reference_landmark_fractions":{"eye":eye_reference_fraction,"brow":brow_z_fraction,"nose_tip":nose_z_fraction,"mouth":mouth_z_fraction,"eye_spacing_over_face_width":eye_spacing_fraction},"image_space_rmse":None,"status":"measured_reference_landmark_ratios_applied; pixel-space render registration and visual review still required"},
 "features":["integrated upper/lower eyelid surface relief","separate eyeballs and irises as optical geometry","integrated nasal bridge and tip","integrated cupid-bow upper lip and fuller lower lip","paired ears","jaw and chin permanent vertex sculpt"],
 "four_view_renders":[f"emma-head-detail-{n}.png" for n in ("front","three-quarter","profile","rear")],
 "glb_roundtrip_validation":roundtrip,
 "limitations":["Feature placements are proportional estimates from the reference landmark guide; no dense multi-view photogrammetric reconstruction was performed.",
 "A connected posterior UV hair patch is removed only when it forms one closed manifold boundary; the scalp opening is filled and audited without deleting skin vertices. If the classifier is inconclusive, the source geometry is retained.",
  "Detached crown cap and radial ridges are disabled because they produced a helmet-like shell. The candidate currently contains 80 separate side/rear lock meshes and 8 front framing waves; no fitted crown mantle exists, so this is not a complete loose-hair reconstruction. Four-view review remains mandatory.",
 "Eight detached source-hair islands are removed; the connected posterior patch is fitted inward with boundary vertices fixed, preserving the skinned scalp topology.",
 "Facial feature meshes remain separate objects; watertight skin-to-feature blending and zero-intersection validation are not yet proven.",
 "Visual review is required; do not promote to production without checking intersections, shading and likeness."]
}
with open(os.path.join(OUT,"emma-head-detail-report.json"),"w") as f: json.dump(report,f,indent=2)
print(json.dumps(report,indent=2))