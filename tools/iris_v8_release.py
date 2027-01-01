"""Backport just the Iris client fix onto the protocol-14 v8 Chinese release after gradlew build."""
from copy import copy
from io import BytesIO
import hashlib
import json
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'out/iris-sky'
BASE = ROOT / 'out/罪冕整合包-v8-中文/SinCrown-Eclipse-Pack-v8-iris-keys-zh.mrpack'
VERSION = 'v8-iris-keys-zh-skyfix'
JAR = 'sincrown-0.8.0.jar'
PATCH = {'com/sincrown/client/mixin/IrisRealmMixin.class', 'sincrown.mixins.json',
         'com/sincrown/config/SinCrownConfig.class', 'com/sincrown/config/SinCrownConfig$1.class'}


def rewrite(source, destination, edits):
    with ZipFile(destination, 'w', ZIP_DEFLATED) as target:
        for info in source.infolist():
            if info.filename not in edits:
                target.writestr(copy(info), source.read(info))
        for name, data in edits.items():
            entry = copy(source.getinfo(name)) if name in source.namelist() else copy(source.getinfo("sincrown.mixins.json"))
            entry.filename = name
            target.writestr(entry, data)
    with ZipFile(destination) as result:
        assert result.testzip() is None and len(result.namelist()) == len(set(result.namelist()))
        assert set(result.namelist()) == set(source.namelist()) | edits.keys()
        for name in result.namelist():
            assert result.read(name) == (edits[name] if name in edits else source.read(name)), name


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    jar, pack = OUT/JAR, OUT/f'SinCrown-Eclipse-Pack-{VERSION}.mrpack'
    with ZipFile(BASE) as base, ZipFile(ROOT/'build/libs'/JAR) as compiled:
        original = base.read('overrides/mods/'+JAR)
        if hashlib.sha256(original).hexdigest() != 'a31f812a5cf9d79cd4d3b0a4aff14dfd168082635a5ba9e4329c16680a20e4b0':
            raise ValueError('Not the v8 release')
        with ZipFile(BytesIO(original)) as old:
            rewrite(old, jar, {name: compiled.read(name) for name in sorted(PATCH)})
        index = json.loads(base.read('modrinth.index.json'))
        index['versionId'] = VERSION
        config = 'overrides/config/sincrown-client.toml'
        rewrite(base, pack, {'overrides/mods/'+JAR: jar.read_bytes(),
                             config: base.read(config).rstrip()+b'\nnativeRealmSkies = true\n',
                             'modrinth.index.json': (json.dumps(index, ensure_ascii=False, indent=2)+'\n').encode()})
    (OUT/'SHA256SUMS.txt').write_text(''.join(hashlib.sha256(p.read_bytes()).hexdigest()+'  '+p.name+'\n' for p in (jar, pack)), 'utf8')
    print('Verified v8 backport:', pack)


if __name__ == '__main__':
    main()

