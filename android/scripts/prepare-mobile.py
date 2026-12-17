#!/usr/bin/env python3
"""Build pinned gomobile with a minimal temporary-module dependency/checksum fix.

Upstream bind.go lists the whole transitive module graph but doesn't require the
source module. Go 1.27 may then scan unrelated uncached modules during tidy.
Record the source module explicitly and seed the bridge with the checked-in
checksums; do not disable checksum verification or change application sources.
"""
import json,os,shutil,subprocess
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]
tools=ROOT/'android/.tools';tools.mkdir(parents=True,exist_ok=True)
env=os.environ.copy();env['GOFLAGS']=(env.get('GOFLAGS','')+' -buildvcs=false').strip()
version='v0.0.0-20261011034528-197770444867'
info=json.loads(subprocess.check_output(['go','mod','download','-json','golang.org/x/mobile@'+version],cwd=ROOT,env=env,text=True))
src=tools/'mobile-src'
if src.exists():
 src.chmod(0o755)
 for p in src.rglob('*'):
  if p.is_dir():p.chmod(0o755)
 shutil.rmtree(src)
shutil.copytree(info['Dir'],src)
p=src/'cmd/gomobile/bind.go';p.chmod(0o644);text=p.read_text();needle='\t\tif mod != nil {\n\t\t\tif mod.Replace != nil {'
assert needle in text,'Pinned gomobile source changed'
text=text.replace(needle,'''		if mod != nil {
            if mod.Main {
                if err := f.AddRequire(mod.Path, "v0.0.0-00010101000000-000000000000"); err != nil { return nil, err }
            }
			if mod.Replace != nil {''');p.write_text(text)
p=src/'cmd/gomobile/build.go';p.chmod(0o644);text=p.read_text();text=text.replace('import (','import (\n"path/filepath"',1);needle='func goModTidyAt(at string, env []string) error {';assert needle in text
text=text.replace(needle,needle+'\n if sum, err := os.ReadFile("go.sum"); err == nil { if err = os.WriteFile(filepath.Join(at,"go.sum"),sum,0644); err != nil { return err } }');p.write_text(text)
subprocess.run(['go','build','-o',str(tools/'gomobile'),'./cmd/gomobile'],cwd=src,env=env,check=True)
(tools/'mobile-version.requested').write_text(version+'-yggwire-2\n')
