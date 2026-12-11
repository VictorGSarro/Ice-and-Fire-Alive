import re, json, uuid, base64, io, sys, math, os
from PIL import Image
src = open(sys.argv[1]).read(); OUT = sys.argv[2]
NAMES = {"body": "corpo", "UpperBody": "tronco", "Loin": "tanga", "LoinBack": "tanga_tras", "Belly": "barriga", "Chest": "peito",
         "Head": "cabeca", "Eye": "olho", "Eye_1": "pupila", "Horn": "chifre", "Horn2": "chifre_ponta", "rightear": "orelha_dir",
         "Leftear": "orelha_esq", "Jaw": "mandibula", "topTeethL": "dentes_cima_esq", "topTeethR": "dentes_cima_dir",
         "bottomTeethL": "dentes_baixo_esq", "bottomTeethR": "dentes_baixo_dir", "rightarm": "braco_dir", "rightarm2": "antebraco_dir",
         "leftarm": "braco_esq", "leftarm2": "antebraco_esq", "rightleg": "coxa_dir", "rightleg2": "canela_dir",
         "leftleg": "coxa_esq", "leftleg2": "canela_esq"}
F = r"(-?[\d.]+)F?"
tw = int(re.search(r"texWidth = (\d+)", src).group(1)); th = int(re.search(r"texHeight = (\d+)", src).group(1))
parts = {}
for n, u, v in re.findall(r"this\.(\w+) = new AdvancedModelBox\(this, (\d+), (\d+)\)", src): parts[n] = dict(uv=[int(u), int(v)], pos=[0, 0, 0], rot=[0, 0, 0], boxes=[], mirror=False, kids=[], parent=None)
for n in re.findall(r"this\.(\w+)\.mirror = true", src): parts[n]["mirror"] = True
for n, *p in re.findall(rf"this\.(\w+)\.setPos\({F}, {F}, {F}\)", src): parts[n]["pos"] = [float(x) for x in p]
for n, *p in re.findall(rf"this\.(\w+)\.addBox\({F}, {F}, {F}, (\d+), (\d+), (\d+), {F}\)", src): parts[n]["boxes"].append([float(x) for x in p])
for n, *p in re.findall(rf"setRotateAngle\((\w+), {F}, {F}, {F}\)", src): parts[n]["rot"] = [float(x) for x in p]
for a, b in re.findall(r"this\.(\w+)\.addChild\(this\.(\w+)\)", src): parts[a]["kids"].append(b); parts[b]["parent"] = a
roots = [n for n, p in parts.items() if p["parent"] is None]
assert all(p["boxes"] for p in parts.values()), [n for n, p in parts.items() if not p["boxes"]]

img = Image.new("RGBA", (tw, th), (138, 135, 131, 255)); buf = io.BytesIO(); img.save(buf, "PNG")
elements = []
# Minecraft model space (Y down, feet at y=24) -> Blockbench (Y up, ground at 0): x -> -x, y -> 24 - y; rotations (-x, -y, z)
def build(n, base):
    p = parts[n]; P = [base[i] + p["pos"][i] for i in range(3)]
    origin = [-P[0], 24 - P[1], P[2]]
    kids = []
    for k, (x, y, z, w, h, d, inf) in enumerate(p["boxes"]):
        frm = [-(P[0] + x + w) - inf, 24 - (P[1] + y + h) - inf, P[2] + z - inf]
        to = [-(P[0] + x) + inf, 24 - (P[1] + y) + inf, P[2] + z + d + inf]
        uid = str(uuid.uuid4())
        elements.append({"name": NAMES.get(n, n), "box_uv": True, "rescale": False, "locked": False, "from": [round(v, 4) for v in frm],
                         "to": [round(v, 4) for v in to], "autouv": 0, "color": 0, "origin": [round(v, 4) for v in origin],
                         "uv_offset": p["uv"], "mirror_uv": p["mirror"], "inflate": inf,
                         "faces": {f: {"uv": [0, 0, 0, 0], "texture": 0} for f in ["north", "east", "south", "west", "up", "down"]},
                         "type": "cube", "uuid": uid})
        kids.append(uid)
    kids += [build(c, P) for c in p["kids"]]
    r = p["rot"]
    return {"name": NAMES.get(n, n), "origin": [round(v, 4) for v in origin],
            "rotation": [round(-math.degrees(r[0]), 4), round(-math.degrees(r[1]), 4), round(math.degrees(r[2]), 4)],
            "color": 0, "uuid": str(uuid.uuid4()), "export": True, "mirror_uv": False, "isOpen": True, "locked": False,
            "visibility": True, "autouv": 0, "children": kids}
outliner = [build(n, [0, 0, 0]) for n in roots]
model = {"meta": {"format_version": "4.10", "model_format": "modded_entity", "box_uv": True},
         "name": "ciclope", "model_identifier": "ciclope", "modded_entity_version": "1.17", "modded_entity_flip_y": True,
         "visible_box": [2, 3, 1], "variable_placeholders": "", "variable_placeholder_buttons": [], "timeline_setups": [],
         "unhandled_root_fields": {}, "resolution": {"width": tw, "height": th}, "elements": elements, "outliner": outliner,
         "textures": [{"path": "", "name": "ciclope.png", "folder": "", "namespace": "", "id": "0", "width": tw, "height": th,
                       "uv_width": tw, "uv_height": th, "particle": False, "use_as_default": False, "layers_enabled": False,
                       "sync_to_project": "", "render_mode": "default", "render_sides": "auto", "frame_time": 1, "frame_order_type": "loop",
                       "frame_order": "", "frame_interpolate": False, "visible": True, "internal": True, "saved": False,
                       "uuid": str(uuid.uuid4()), "relative_path": "../textures/ciclope.png",
                       "source": "data:image/png;base64," + base64.b64encode(buf.getvalue()).decode()}], "animations": []}
os.makedirs(OUT + "/modelos/ciclope", exist_ok=True)
json.dump(model, open(OUT + "/modelos/ciclope/ciclope.bbmodel", "w"), indent=1, ensure_ascii=False)
img.save(OUT + "/modelos/ciclope/ciclope.png")
print(len(elements), "cubos, raiz:", roots, "textura", tw, th)
