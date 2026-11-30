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
    report["mesh_objects"].append({
        "name": obj.name,
        "vertices": len(obj.data.vertices),
        "polygons": len(obj.data.polygons),
        "materials": [m.name if m else None for m in obj.data.materials],
        "uv_layers": len(obj.data.uv_layers),
        "shape_keys": [k.name for k in obj.data.shape_keys.key_blocks] if obj.data.shape_keys else [],
        "vertex_groups": len(obj.vertex_groups),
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

with open(os.path.join(out_dir, "emma-blender-inspection.json"), "w", encoding="utf-8") as f:
    json.dump(report, f, indent=2)
print(json.dumps(report, indent=2))
