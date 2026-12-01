# R8 rules for the instrumented-test APK (R8 runs on it because debug has optimization enabled).
# A test dependency references this JDK-only annotation-processing class, which Android doesn't have.
-dontwarn javax.lang.model.element.Modifier
