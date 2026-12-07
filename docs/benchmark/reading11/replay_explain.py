"""Replay complete, unedited generations in the installed Android shadow test APK."""
import argparse
import base64
from collections import Counter
import hashlib
import json
from pathlib import Path
import re
import subprocess


def replay(adb, serial, manifest, candidates, output, split="validation", policy=None):
    validation = {r['id']: r for r in map(json.loads, manifest.read_text().splitlines())
                  if r['split'] == split}
    rows = list(map(json.loads, candidates.read_text().splitlines()))
    if [r['id'] for r in rows] != list(validation):
        raise ValueError("Expected all records of the selected split in manifest order")
    cases = []
    for row in rows:
        reference = validation[row['id']]
        status = 'QC_HOLD' if reference['qc_hold'] else 'GENERATED'
        if row['sha256'] != reference['sha256'] or row['status'] != status:
            raise ValueError(f"Case mismatch: {row['id']}")
        if status == 'GENERATED':
            cases.append(dict(id=row['id'], raw=row['raw'], target=reference['target']))
    scores = {}
    logs = []
    for start in range(0, len(cases), 4):
        group = cases[start:start+4]
        encoded = base64.b64encode(json.dumps(group).encode()).decode()
        cmd = [adb, '-s', serial, 'shell', 'am', 'instrument', '-w', '-r', '-e', 'class',
               'com.cosmasbio.mark1.shadow.ReadingShadowTest#scoreGeneratedExplanationContracts',
               '-e', 'explainCases', encoded, 'com.cosmasbio.mark1.shadow.test/androidx.test.runner.AndroidJUnitRunner']
        if policy:
            cmd[-1:-1] = ['-e', 'explainPolicy', policy]
        log = subprocess.check_output(cmd, text=True)
        found = re.findall(r'^INSTRUMENTATION_STATUS: contractScore=(\w+)=(\w+)\s*$', log, re.M)
        if 'OK (1 test)' not in log or [key for key, _ in found] != [r['id'] for r in group]:
            raise RuntimeError(log[-3000:])
        scores.update(found)
        logs.append(log)
    summary = dict(generated=len(cases), held=len(rows)-len(cases),
                   reasons=dict(Counter(scores.values())), scores=scores,
                   raw_file_sha256=hashlib.sha256(candidates.read_bytes()).hexdigest())
    output.mkdir(parents=True, exist_ok=True)
    (output/'android.txt').write_text(''.join(logs))
    (output/'scores.json').write_text(json.dumps(summary, indent=2)+'\n')
    print(summary['reasons'])


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('adb')
    parser.add_argument('serial')
    for name in ('manifest', 'candidates', 'output'):
        parser.add_argument(name, type=Path)
    parser.add_argument('--split', choices=['train', 'validation', 'test'], default='validation')
    parser.add_argument('--policy', choices=['synthetic-control-only-v1'])
    replay(**vars(parser.parse_args()))
