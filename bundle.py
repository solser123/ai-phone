from pathlib import Path
import zipfile
files=['README.md','AGENTS.md','settings.gradle.kts','build.gradle.kts','gradle.properties','check.py','bundle.py','.github/workflows/android.yml','.gitignore']
for m in ('core','connect'):
    files.extend([m+'/build.gradle.kts',m+'/src/main/AndroidManifest.xml'])
files.extend('core/src/main/java/kr/chae/korean/'+x+'.kt' for x in ['MainActivity','Vault','SourceProvider'])
files.append('connect/src/main/java/kr/chae/connect/Rates.kt')
out=Path('core/src/main/assets/CHAE-source.zip')
out.parent.mkdir(exist_ok=True)
with zipfile.ZipFile(out,'w',zipfile.ZIP_DEFLATED) as z:
    for f in files:
        assert Path(f).resolve()==Path.cwd()/f
        z.write(f)
