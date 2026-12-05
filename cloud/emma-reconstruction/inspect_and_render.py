import bpy, json, math, os
from mathutils import Vector

src = os.environ.get("EMMA_GLB", "app/src/main/assets/english_omega_pwa/emma-assets/emma-base-rigged.glb")
out_dir = os.environ.get("EMMA_OUT", "docs/emma-assets")
os.makedirs(out_dir, exist_ok=True)

bpy.ops.object.select_all(action="SELECT")
bpy.ops.object.delete(use_global=False)
bpy.ops.import_scene.gltf(filepath=src)

meshes = [o for o in bpy.context.scene.objects if o.type == "MESH"]
armatures = [o for o in bpy.context.scene.objects if o.type == "ARMATURE"]
actions = list(bpy.data.actions)
report = {
    "source": src,
    "mesh_objects": [],
    "armatures": [],
    "actions": [{"name": a.name, "frame_range": [float(a.frame_range[0]), float(a.frame_range[1])]} for a in actions],
}
for obj in meshes:
    group_stats = []
    for group in obj.vertex_groups:
        weights = []
        for vertex in obj.data.vertices:
            for assignment in vertex.groups:
                if assignment.group == group.index and assignment.weight > 0.0:
                    weights.append(float(assignment.weight))
                    break
        group_stats.append({
            "name": group.name,
            "weighted_vertices": len(weights),
            "weight_min": min(weights) if weights else 0.0,
            "weight_max": max(weights) if weights else 0.0,
            "weight_mean": sum(weights) / len(weights) if weights else 0.0,
        })
    assigned_vertices = sum(1 for vertex in obj.data.vertices if len(vertex.groups) > 0)
    object_corners = [obj.matrix_world @ Vector(corner) for corner in obj.bound_box]
    object_min = [min(v[i] for v in object_corners) for i in range(3)]
    object_max = [max(v[i] for v in object_corners) for i in range(3)]
    report["mesh_objects"].append({
        "name": obj.name,
        "vertices": len(obj.data.vertices),
        "polygons": len(obj.data.polygons),
        "world_bounds": {"min": object_min, "max": object_max},
        "unrigged_unweighted_object": (len(obj.vertex_groups) == 0 and assigned_vertices == 0),
        "materials": [m.name if m else None for m in obj.data.materials],
        "uv_layers": len(obj.data.uv_layers),
        "shape_keys": [k.name for k in obj.data.shape_keys.key_blocks] if obj.data.shape_keys else [],
        "vertex_groups": len(obj.vertex_groups),
        "weighted_vertices": assigned_vertices,
        "unweighted_vertices": len(obj.data.vertices) - assigned_vertices,
        "vertex_group_weight_stats": group_stats,
        "parent": obj.parent.name if obj.parent else None,
    })
for rig in armatures:
    report["armatures"].append({
        "name": rig.name,
        "bones": len(rig.data.bones),
        "bone_names": [b.name for b in rig.data.bones],
        "parent": rig.parent.name if rig.parent else None,
    })
if not meshes:
    raise RuntimeError("GLB import produced no mesh objects")
if not armatures:
    raise RuntimeError("GLB import produced no armature")

# Render the neutral bind/rest pose rather than the first frame of a run cycle.
for rig in armatures:
    rig.data.pose_position = "REST"
    if rig.animation_data:
        rig.animation_data.action = None
        for track in rig.animation_data.nla_tracks:
            track.mute = True

report["bounds"] = {}
coords = []
for obj in meshes:
    for corner in obj.bound_box:
        coords.append(obj.matrix_world @ Vector(corner))
mins = [min(v[i] for v in coords) for i in range(3)]
maxs = [max(v[i] for v in coords) for i in range(3)]
report["bounds"] = {"min": mins, "max": maxs, "dimensions": [maxs[i]-mins[i] for i in range(3)]}

# Neutral studio preview, framed from the imported mesh bounds.
center = Vector([(mins[i]+maxs[i])*0.5 for i in range(3)])
# Use CPU Cycles for deterministic headless rendering on GitHub runners.
# EEVEE requires an EGL/OpenGL context that is not guaranteed on hosted runners.
scene = bpy.context.scene
scene.render.engine = "CYCLES"
scene.cycles.device = "CPU"
scene.cycles.samples = 16
scene.render.resolution_x = 900
scene.render.resolution_y = 900
scene.render.resolution_percentage = 80
scene.render.image_settings.file_format = "PNG"
scene.render.film_transparent = False
scene.world.color = (0.055, 0.065, 0.085)
distance = max(report["bounds"]["dimensions"]) * 2.5
ortho_scale = max(report["bounds"]["dimensions"]) * 1.28
bpy.ops.object.light_add(type="AREA", location=(center.x-3, center.y-4, maxs[2]+3))
key = bpy.context.object
key.data.energy = 1800
key.data.shape = "DISK"
key.data.size = 5
key.rotation_euler = (Vector(center)-key.location).to_track_quat("-Z","Y").to_euler()
bpy.ops.object.light_add(type="AREA", location=(center.x+3, center.y+2, center.z+1))
fill = bpy.context.object
fill.data.energy = 900
fill.data.size = 4
fill.rotation_euler = (Vector(center)-fill.location).to_track_quat("-Z","Y").to_euler()

# Blender's front view looks from -Y; Z is the vertical axis.
# Render four orthographic directions so the face and silhouette can be checked.
preview_views = {
    "front": (0.0, -1.0, 0.08),
    "rear": (0.0, 1.0, 0.08),
    "left": (-1.0, 0.0, 0.08),
    "right": (1.0, 0.0, 0.08),
}
report["preview_views"] = list(preview_views.keys())
for view_name, direction_vector in preview_views.items():
    offset = Vector(direction_vector) * distance
    bpy.ops.object.camera_add(location=center + offset)
    camera = bpy.context.object
    direction = center - camera.location
    camera.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()
    camera.data.type = "ORTHO"
    camera.data.ortho_scale = ortho_scale
    scene.camera = camera
    scene.render.filepath = os.path.join(out_dir, f"emma-base-{view_name}-preview.png")
    bpy.ops.render.render(write_still=True)
    bpy.data.objects.remove(camera, do_unlink=True)

# Derive a head crop from the actual Head vertex group, not a guessed portrait plane.
head_points = []
for obj in meshes:
    head_group = obj.vertex_groups.get("Head")
    if head_group:
        for vertex in obj.data.vertices:
            if any(g.group == head_group.index and g.weight >= 0.05 for g in vertex.groups):
                head_points.append(obj.matrix_world @ vertex.co)
if head_points:
    head_min = Vector([min(v[i] for v in head_points) for i in range(3)])
    head_max = Vector([max(v[i] for v in head_points) for i in range(3)])
else:
    # Conservative fallback: upper 22% of the measured mesh bounds.
    head_min = Vector((mins[0], mins[1], maxs[2] - (maxs[2]-mins[2])*0.22))
    head_max = Vector((maxs[0], maxs[1], maxs[2]))
head_center = (head_min + head_max) * 0.5
head_size = max(head_max[i] - head_min[i] for i in range(3))
report["head_bounds"] = {"min": list(head_min), "max": list(head_max), "dimensions": list(head_max-head_min), "source": "Head vertex group" if head_points else "upper-mesh fallback"}
head_distance = max(head_size * 3.2, 0.8)
head_ortho = max(head_size * 1.65, 0.6)
head_views = {
    "head-front": (0.0, -1.0, 0.05),
    "head-rear": (0.0, 1.0, 0.05),
    "head-left": (-1.0, 0.0, 0.05),
    "head-right": (1.0, 0.0, 0.05),
}
report["head_preview_views"] = list(head_views.keys())
for view_name, direction_vector in head_views.items():
    camera_offset = Vector(direction_vector) * head_distance
    bpy.ops.object.camera_add(location=head_center + camera_offset)
    camera = bpy.context.object
    camera.rotation_euler = (head_center - camera.location).to_track_quat("-Z", "Y").to_euler()
    camera.data.type = "ORTHO"
    camera.data.ortho_scale = head_ortho
    scene.camera = camera
    scene.render.filepath = os.path.join(out_dir, f"emma-base-{view_name}-preview.png")
    bpy.ops.render.render(write_still=True)
    bpy.data.objects.remove(camera, do_unlink=True)

with open(os.path.join(out_dir, "emma-blender-inspection.json"), "w", encoding="utf-8") as f:
    json.dump(report, f, indent=2)
print(json.dumps(report, indent=2))
