#!/usr/bin/env python3
"""Build and sign development artifacts, keeping all private material in ignored .private/."""
import argparse, hashlib, json, os, pathlib, secrets, shutil, subprocess, zipfile, tempfile, re
from mixin_release_check import verify_mixin_initializers
parser=argparse.ArgumentParser()
parser.add_argument("--offline",action="store_true",help="Build from already verified local dependencies")
parser.add_argument("--protected",action="store_true",help="Sign a restricted distribution with an independent application key")
parser.add_argument('--signing-dir',type=pathlib.Path,help='Owner-only application signing identity directory')
args=parser.parse_args()
if not __debug__:raise RuntimeError("release validation requires assertions")
os.environ.pop("OPENAI_API_KEY",None)

root = pathlib.Path(__file__).resolve().parents[1]
jdk = pathlib.Path(os.environ['JAVA_HOME']) / 'bin'
version, = re.findall(r"(?m)^\s*version\s*=\s*'([0-9A-Za-z.+-]+)'\s*$", (root/'build.gradle').read_text())
for side in ('client', 'server'):
    metadata = (root/side/'src/main/resources/META-INF/mods.toml').read_text()
    if re.findall(r'(?m)^version="([^"]+)"$', metadata) != [version]:
        raise ValueError(f'{side} mod version does not match Gradle {version}')
private = root / '.private'
private.mkdir(mode=0o700, exist_ok=True)
private.chmod(0o700)
def identity(directory):
    directory.mkdir(mode=0o700,parents=True,exist_ok=True)
    password_file=directory/'development-password.txt'
    store=directory/'development.p12'
    if store.exists() and not password_file.is_file():raise RuntimeError('Missing existing signing credential')
    if not password_file.exists():
        fd=os.open(password_file,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
        with os.fdopen(fd,'w') as output:output.write(secrets.token_urlsafe(32))
    env=dict(os.environ,ABTO_KEYSTORE_PASSWORD=password_file.read_text().strip())
    if not store.exists():
        if (directory/'public-pin.txt').exists():raise RuntimeError('Refusing to replace a missing private key behind an existing pin')
        subprocess.run([str(jdk/'keytool'),'-genkeypair','-alias','abto-development','-keyalg','EC',
                        '-groupname','secp384r1','-sigalg','SHA384withECDSA','-validity','365',
                        '-dname','CN=ABTO Development Only','-storetype','PKCS12','-keystore',str(store),
                        '-storepass:env','ABTO_KEYSTORE_PASSWORD','-noprompt'],check=True,env=env)
        store.chmod(0o600)
    with tempfile.TemporaryDirectory(prefix='abto-pin-') as space:
        temp=pathlib.Path(space)/'pin'
        subprocess.run([str(jdk/'java'),str(root/'tools/DevelopmentIdentity.java'),str(store),str(temp)],check=True,env=env)
        pin=directory/'public-pin.txt'
        if pin.exists() and pin.read_text().strip()!=temp.read_text().strip():raise RuntimeError('Identity mismatch')
        if not pin.exists():shutil.copyfile(temp,pin)
    return store,env

public=pathlib.Path(os.environ.get('ABTO_AUTHORITY_DIR',private/'authority')).expanduser().resolve()/'verification.der'
if not public.is_file() or public.stat().st_size!=44:raise ValueError("Provision the service identity first")
authority=public.read_bytes().hex()
if not (private/'public-pin.txt').exists() or not args.protected:identity(private)
key_dir=(args.signing_dir or private/'signing').resolve()
if key_dir==private.resolve() or (key_dir.is_relative_to(root) and not key_dir.is_relative_to(private)):raise ValueError('Keep signing keys outside source files')
if args.signing_dir and not (key_dir/'development.p12').is_file():raise ValueError('Expected existing application signing key')
store,env=identity(key_dir)
signer=(key_dir/'public-pin.txt').read_text().strip()
server_pin=(private/'public-pin.txt').read_text().strip()
if not re.fullmatch('[a-fA-F0-9]{64}',server_pin) or signer.lower()==server_pin.lower():raise RuntimeError('Independent transport identity required')
workspace=tempfile.TemporaryDirectory(prefix='abto-release-')
checkout=pathlib.Path(workspace.name)/'source'
shutil.copytree(root,checkout,ignore=shutil.ignore_patterns('.gradle','build','run','.private','.git','maintenance','__pycache__'))
if args.protected:
    policy=checkout/'release.pro'
    rules=policy.read_text()
    original='-keep class ** { public protected *; }'
    assert rules.count(original)==1
    internal=('client.ClientRuntime','client.ClientPrewarm','server.ServerPrewarm','server.StrictTransfers','server.ServerTransfers','server.GeneratedBaselines')
    exclusions=','.join('!com.abto.'+name+'**' for name in internal)
    policy.write_text(rules.replace(original,'-keep class '+exclusions+',** { public protected *; }'))
    client_rules=policy.read_text().replace('-dontshrink\n','')
    prune=('core.RuntimeOptions','core.Protocol**','core.ServiceProof**','core.Proof**','core.Prewarm','core.Baseline**','core.Delta**',
           'core.ChunkDemand','core.Compression**','minecraft.InitialChanges**','minecraft.GenerationDescriptor',
           'minecraft.ChunkSnapshots**','minecraft.Measurements**','minecraft.NativeUpdates**')
    keep_client=','.join('!com.abto.'+name for name in prune)
    client_rules=client_rules.replace('-keep class '+exclusions+',**', '-keep class '+keep_client+','+exclusions+',**')
    client_rules+='\n-keep,allowshrinking class com.abto.minecraft.ChunkSnapshots** { public protected *; }\n'
    client_rules+='-keep,allowshrinking class com.abto.minecraft.Measurements** { public protected *; }\n'
    client_rules+='-keep,allowshrinking class com.abto.core.RuntimeOptions { public protected *; }\n'
    (checkout/'release-client.pro').write_text(client_rules)
    guard=checkout/'minecraft/src/main/java/com/abto/minecraft/Distribution.java'
    code=guard.read_text()
    assert code.count('String SIGNER="";')==1
    code=code.replace('public static final boolean DEVELOPMENT=true;', 'public static final boolean DEVELOPMENT=false;')
    code=code.replace('String SERVICE="";','String SERVICE="'+authority+'";').replace('String TRANSPORT="";','String TRANSPORT="'+server_pin+'";')
    guard.write_text(code.replace('String SIGNER="";','String SIGNER="'+signer+'";'))
subprocess.run([str(checkout/'gradlew'),'-p',str(checkout),'verify','dist',':server:obfuscate',':client:obfuscate',':core:testObfuscated',
                '-PabtoAuthorityPublicFile='+str(public),'-PabtoPinFile='+str(private/'public-pin.txt'),'--console=plain',*(['--offline'] if args.offline else [])],check=True)
release=root/'build'/('protected-development' if args.protected else 'development-release')
release.mkdir(parents=True, exist_ok=True)
status = 'BETA' if version.endswith('-beta') else 'DEVELOPMENT'
manifest = {'version':version,'status':status+'; not production acceptance', 'minecraft':'26.2', 'forge':'65.1.3', 'java':25,
            'authoritySpkiSha256':hashlib.sha256(public.read_bytes()).hexdigest(),'serverSpkiSha256':server_pin,'signerSpkiSha256':signer,'restricted':args.protected, 'files':{}}
for side in ('client','server'):
    source = checkout/side/'build'/'obfuscated'/f'ABTO-{side}-{version}.jar'
    verify_mixin_initializers(source, os.environ['JAVA_HOME'])
    with zipfile.ZipFile(source) as jar:
        names = jar.namelist()
        assert jar.read('META-INF/mods.toml') == (root/side/'src/main/resources/META-INF/mods.toml').read_bytes(), 'mod metadata mismatch'
        assert f'Implementation-Version: {version}' in jar.read('META-INF/MANIFEST.MF').decode().splitlines(), 'manifest version mismatch'
        assert jar.read('META-INF/NOTICE-ABTO.txt') == (root/'RIGHTS.md').read_bytes(), 'rights notice absent or stale'
        assert jar.read('META-INF/LICENSE-ABTO.txt') == (root/'LICENSE').read_bytes(), 'ABTO license absent or stale'
        assert jar.read('META-INF/THIRD_PARTY.md') == (root/'THIRD_PARTY.md').read_bytes(), 'third-party notice absent or stale'
        assert 'META-INF/LICENSE-C2ME.txt' in names and 'META-INF/LICENSE-JIMFS.txt' in names, 'third-party license missing'
        assert not any('.private/' in n or 'private-mapping' in n or n.endswith(('.jks','.keystore','.pfx','.java')) or pathlib.PurePosixPath(n).name in ('development-password.txt','.env') for n in names), 'private or source material in jar'
        assert not any(n.endswith(('.p12','.pk8','.key','.pem')) for n in names), 'private material in jar'
        assert not any(n.startswith('com/abto/gametest/') or 'LegacyWorldgenPriorities' in n for n in names), 'test code in release'
        assert not any(n.startswith(('data/abto/test_instance/','data/abto/test_environment/')) for n in names), 'test data in release'
        assert not any(any(test in n for test in ('PreviewSmoke','LoopbackClientAudit','WorldgenWriteAuditMixin','AquiferAuditMixin','LoginAuditMixin','HandshakeAuditMixin')) or n.startswith('com/abto/smoke/') for n in names), 'client fixture in release'
        assert not any(any(test in n for test in ('TransferRegressionTest','ManifestTransferTest','EarlyGenerationTest','StrictTransferTest','AuthorityResidencyTest')) for n in names), 'authority test in release'
        forbidden = 'com/abto/server/' if side=='client' else 'com/abto/client/'
        assert not any(n.startswith(forbidden) for n in names), 'wrong side code in jar'
        assert jar.read('abto-service.spki')==public.read_bytes()
        if args.protected:
            anchor=jar.read('com/abto/minecraft/Distribution.class')
            assert server_pin.encode() in anchor and authority.encode() in anchor
        if side=='client':
            assert not any(n.startswith(('data/abto/worldgen/world_preset/', 'com/abto/minecraft/AuthorityChanges','com/abto/minecraft/AuthorityDescriptor')) for n in names)
            for component in ('AuthorityIssuer','GenerationBudget','GenerationGovernor','FrontierPolicy','ServerLoadPolicy','Transfer','InFlight'):
                assert not any(n.startswith('com/abto/core/'+component) for n in names),component
            assert not any(b'java/security/spec/PKCS8EncodedKeySpec' in jar.read(n) or b'java/security/KeyStore' in jar.read(n) for n in names if n.startswith('com/abto/') and n.endswith('.class'))

            assert 'com/abto/core/ServerIdentity.class' not in names
            assert 'com/abto/core/WorkCredits.class' not in names
            assert not any(n.startswith('com/abto/core/OwnerMailbox') for n in names)
            assert jar.read('abto-server.spki.sha256').decode().strip()==manifest['serverSpkiSha256']
    with zipfile.ZipFile(source) as archive:
        embedded=signer.encode() in archive.read("com/abto/minecraft/Distribution.class")
        assert embedded==args.protected,"distribution seal profile mismatch"
        if args.protected:
            symbols=('client/ClientRuntime','client/ClientPrewarm','server/ServerPrewarm','server/StrictTransfers','server/ServerTransfers','server/GeneratedBaselines')
            assert not any(name.startswith(tuple('com/abto/'+symbol for symbol in symbols)) for name in archive.namelist()),"internal names retained"
    target=release/source.name
    shutil.copy2(source,target)
    subprocess.run([str(jdk/'jarsigner'), '-keystore', str(store), '-storepass:env', 'ABTO_KEYSTORE_PASSWORD',
                    '-sigfile','ABTO','-sigalg','SHA384withECDSA','-digestalg','SHA-256',str(target),'abto-development'], check=True, env=env)
    subprocess.run([str(jdk/'jarsigner'), '-verify', str(target)],check=True,env=env)
    subprocess.run([str(jdk/'java'),str(root/'minecraft/src/main/java/com/abto/minecraft/ReleaseIntegrity.java'),str(target),signer,side],check=True)
    manifest['files'][target.name]={'bytes':target.stat().st_size,'sha256':hashlib.sha256(target.read_bytes()).hexdigest()}
(release/'manifest.json').write_text(json.dumps(manifest,indent=2)+'\n')
for notice in ('LICENSE','RIGHTS.md','THIRD_PARTY.md'):
    shutil.copy2(root/notice,release/notice)
workspace.cleanup()
print('Signed',status,'artifacts:',release)
print('Private identity stays in .private; never distribute that directory.')
