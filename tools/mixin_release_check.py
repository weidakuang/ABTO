"""Check packaged Mixin constructor metadata before signing/distributing a JAR."""
import pathlib,re,subprocess,zipfile

def verify_mixin_initializers(jar, java_home):
    with zipfile.ZipFile(jar) as source:
        classes=sorted(n[:-6].replace('/','.') for n in source.namelist()
                       if '/mixin/' in n and n.endswith('.class'))
    assert classes, 'no packaged mixins: '+str(jar)
    dump=subprocess.run([str(pathlib.Path(java_home)/'bin/javap'),'-p','-c','-l',
                         '-classpath',str(jar),*classes],check=True,capture_output=True,text=True).stdout
    checked=[]
    for block in re.split(r'(?m)(?=^(?:(?:public|protected|private|abstract|final|static) )*(?:class|interface) \S+)' ,dump):
        header=re.match(r'(?:(?:public|protected|private|abstract|final|static) )*(?:class|interface) ([\w.$]+)',block)
        if not header:continue
        name=header[1]
        # javap separates each method declaration at two spaces; code has deeper indentation.
        for method in re.split(r'(?m)(?=^  \S)',block):
            if name+'(' not in method.split('\n',1)[0] or 'putfield' not in method:continue
            assert 'LineNumberTable:' in method, 'Mixin field initialization needs constructor line numbers: '+name
            checked.append(name)
    assert 'com.abto.minecraft.mixin.ClimateCompilerMixin' in checked, 'climate initializer was not inspected'
    assert 'com.abto.minecraft.mixin.QueuedGenerationPriorityMixin' in checked, 'priority initializer was not inspected'
    return checked

if __name__=='__main__':
    import os,sys
    print(verify_mixin_initializers(pathlib.Path(sys.argv[1]),os.environ['JAVA_HOME']))
