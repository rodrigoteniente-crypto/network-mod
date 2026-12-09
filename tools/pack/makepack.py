# Rebuilds NETWORK.mrpack: the same mod list plus Not Enough Animations (client only), Simple Voice Chat (both sides), the new version number, and our own jar in overrides.
# Downloads the extra jars to hash them.
import hashlib, json, re, sys, urllib.request, zipfile

src, jar, out, version = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4]
EXTRA = [
    ("https://cdn.modrinth.com/data/MPCX6s5C/versions/f9RkhlA0/notenoughanimations-neoforge-1.12.7-mc1.21.1.jar",
     "mods/notenoughanimations-neoforge-1.12.7-mc1.21.1.jar", {"client": "required", "server": "unsupported"}),
    ("https://cdn.modrinth.com/data/9eGKb6K1/versions/dbzBkplC/voicechat-neoforge-1.21.1-2.6.21.jar",
     "mods/voicechat-neoforge-1.21.1-2.6.21.jar", {"client": "required", "server": "required"}),
    # Spatial GUI (inventory as a 3D plane in front of you) and Cloth Config, which it needs: client only.
    # (1.7.2: the newer ones need YACL, whose bundled libraries clash with another mod's in the same game)
    ("https://cdn.modrinth.com/data/9s6osm5g/versions/izKINKFg/cloth-config-15.0.140-neoforge.jar",
     "mods/cloth-config-15.0.140-neoforge.jar", {"client": "required", "server": "unsupported"}),
    ("https://cdn.modrinth.com/data/zLBn2IE4/versions/AOtJWaA9/spatial-gui-1.7.2%2B1.21.1-neoforge.jar",
     "mods/spatial-gui-1.7.2+1.21.1-neoforge.jar", {"client": "required", "server": "unsupported"}),
    # First Person Model: you see your own body and legs when you look down (it needs Not Enough Animations, already here)
    ("https://cdn.modrinth.com/data/H5XMjpHi/versions/eaj8cYpD/firstperson-neoforge-2.7.3-mc1.21.1.jar",
     "mods/firstperson-neoforge-2.7.3-mc1.21.1.jar", {"client": "required", "server": "unsupported"}),
    # Chat Heads: each chat line with the face of who wrote it (client only; Cloth Config, above, for its settings)
    ("https://cdn.modrinth.com/data/Wb5oqrBJ/versions/BBw4KFaY/chat_heads-0.15.3-neoforge-1.21.jar",
     "mods/chat_heads-0.15.3-neoforge-1.21.jar", {"client": "required", "server": "unsupported"}),
]

def entry(url, path, env):
    data = urllib.request.urlopen(url, timeout=60).read()
    return {"path": path, "hashes": {"sha1": hashlib.sha1(data).hexdigest(), "sha512": hashlib.sha512(data).hexdigest()},
            "env": env, "downloads": [url], "fileSize": len(data)}

z = zipfile.ZipFile(src)
idx = json.loads(z.read('modrinth.index.json'))
idx['versionId'] = version
names = [re.split(r'[-_+](?=v?\d)', e[1].split('/')[-1])[0] for e in EXTRA]   # an older version of the same mod goes out
names += ['yet_another_config_lib', 'LittleTiles', 'CreativeCore', 'immersive_furniture']   # Immersive Furniture out in 0.62.2 (asked)   # LittleTiles (and its library) out in 0.61.8: NETWORK does not use it   # tried in 0.36.0 and dropped: it clashes with another mod's libraries
idx['files'] = [f for f in idx['files'] if not any(n in f['path'] for n in names)] + [entry(*e) for e in EXTRA]
with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as o:
    o.writestr('modrinth.index.json', json.dumps(idx, indent=1))
    for n in z.namelist():   # keep any other override the pack had
        if n.startswith('overrides/') and not n.endswith('network-client.jar'):
            o.writestr(n, z.read(n))
    o.write(jar, 'overrides/mods/network-client.jar')
print('pack', version, len(idx['files']), 'mods + network-client.jar')
for f in idx['files'][-len(EXTRA):]: print(f['path'], f['fileSize'], f['hashes']['sha1'])
