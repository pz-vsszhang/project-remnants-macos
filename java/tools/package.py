from pathlib import Path
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED
import sys

classes = Path(sys.argv[1])
with ZipFile(sys.argv[2], 'w') as jar:
    def add(path, name):
        entry = ZipInfo(str(name))
        entry.compress_type = ZIP_DEFLATED
        jar.writestr(entry, path.read_bytes())

    add(Path('src/META-INF/MANIFEST.MF'), 'META-INF/MANIFEST.MF')
    for path in sorted(classes.rglob('*.class')):
        add(path, path.relative_to(classes))
