import re, sys, glob, os

def decls(path):
    s=open(path,encoding='utf-8').read()
    out=set()
    # top-level / member fun and property names
    for m in re.finditer(r'\b(?:fun|val|var)\s+(?:<[^>]+>\s*)?([A-Za-z_][A-Za-z0-9_]*)', s):
        out.add(m.group(1))
    # class/object names
    for m in re.finditer(r'\b(?:class|object|enum class|interface)\s+([A-Za-z_][A-Za-z0-9_]*)', s):
        out.add(m.group(1))
    # public members inside objects (e.g. VAL names)
    return out

# scan every declaration available in the two source roots we care about
symbols=set()
for root in ['app/src/main/java/com/example/domain/clinical/model',
             'app/src/main/java/com/example/core/clinical',
             'app/src/main/java/com/example/core/storage',
             'app/src/main/java/com/example/domain/dosage']:
    for f in glob.glob(root+'/*.kt'):
        symbols |= decls(f)
compiled = set()
for f in glob.glob('.cache/out/b3/**/*.class', recursive=True):
    compiled.add(os.path.basename(f).split('$')[0].replace('.class',''))

targets=[
 'app/src/main/java/com/example/ui/components/EmergencyPharmacopeiaPanel.kt',
 'app/src/main/java/com/example/ui/components/GraphTriageBridgePanel.kt',
 'app/src/main/java/com/example/ui/screens/CalculatorsScreen.kt',
 'app/src/main/java/com/example/ui/screens/ClinicalIntelligenceScreen.kt',
 'app/src/main/java/com/example/data/repository/AiCaseFailoverOrchestrator.kt',
]
model_members=set()
for f in glob.glob('app/src/main/java/com/example/domain/clinical/model/*.kt'):
    model_members |= decls(f)
for f in glob.glob('app/src/main/java/com/example/core/clinical/*.kt'):
    model_members |= decls(f)
for f in glob.glob('app/src/main/java/com/example/core/storage/*.kt'):
    model_members |= decls(f)

# names referenced as X.foo where X is one of our types
missing=[]
for t in targets:
    s=open(t,encoding='utf-8').read()
    for typ in ['EmergencyPharmacopeiaItem','FormattedPharmaCard','GraphTriageBridgeMapping','GraphNode',
                'GraphDiseaseMatch','BenchmarkTestResult','BenchmarkSuite','ClinicalGraphRuntimeEngine',
                'ClinicalCalculatorModel','ClinicalDecisionTree','DecisionNode','TopicCapsules','CrClResult',
                'ClinicalDosageEngine','ExtendedVaultLoader','MedicalCalculatorRegistry']:
        for m in re.finditer(r'\b'+typ+r'\.([a-zA-Z_][A-Za-z0-9_]*)', s):
            name=m.group(1)
            if name not in model_members and name not in compiled:
                missing.append((os.path.basename(t), typ, name))
seen=set()
for x in missing:
    if x not in seen:
        seen.add(x); print("UNVERIFIED REF:", x)
print("audited files:", len(targets), "| unresolved:", len(seen))
