package tools.vitruv.neojoin.vitruv.generator.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.impl.EPackageRegistryImpl;
import org.eclipse.emf.ecore.plugin.EcorePlugin;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.xtext.common.types.JvmGenericType;
import org.eclipse.xtext.common.types.JvmType;
import org.eclipse.xtext.common.types.JvmTypeReference;
import org.eclipse.xtext.common.types.TypesFactory;
import org.eclipse.xtext.xbase.XbasePackage;
import org.eclipse.xtext.xbase.jvmmodel.JvmTypeReferenceBuilder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import pcm_mockup.Pcm_mockupPackage;
import tools.vitruv.neojoin.ast.AstPackage;
import tools.vitruv.neojoin.jvmmodel.TypeRegistry;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Checks which packages of the global registry get a type: only those whose code the project sees,
 * and the packages that these refer to.
 */
class GeneratorBackedSourceTypeRegistryInitializationTest {
    private final EPackageRegistryImpl registry = new EPackageRegistryImpl();

    private final EPackage source = createPackage("source", "http://example.org/source");
    private final EClass holder = createClass(source, "Holder");

    @BeforeAll
    static void registerGenModels() {
        // registers the genmodel of the test meta-models of the class path (plugin.xml)
        EcorePlugin.ExtensionProcessor.process(null);
    }

    @Test
    void registersTypesOnlyForPackagesWhoseCodeTheProjectSees() {
        EClass component = Pcm_mockupPackage.Literals.COMPONENT;
        addReference(holder, "component", component);
        // as in the global registry of a build: NeoJoin's grammar package has no genmodel and
        // refers to Ecore and to Xbase, whose code the project does not see
        registry.put(source.getNsURI(), source);
        registry.put(EcorePackage.eNS_URI, EcorePackage.eINSTANCE);
        registry.put(AstPackage.eNS_URI, AstPackage.eINSTANCE);
        registry.put(XbasePackage.eNS_URI, XbasePackage.eINSTANCE);
        registry.put(Pcm_mockupPackage.eNS_URI, Pcm_mockupPackage.eINSTANCE);
        TypeRegistry typeRegistry = new TypeRegistry(URI.createURI("test:/types"));

        initialize(
                typeRegistry,
                name -> name.startsWith("pcm_mockup.") || name.startsWith("org.eclipse.emf."));

        assertNotNull(typeRegistry.getClass(holder));
        JvmGenericType generated = typeRegistry.getClass(component);
        assertNotNull(generated);
        assertEquals("pcm_mockup.Component", generated.getIdentifier());
        assertFalse(typeRegistry.getContents().contains(generated));
        assertNull(typeRegistry.getClass(AstPackage.Literals.VIEW_TYPE_DEFINITION));
        assertNull(typeRegistry.getClass(XbasePackage.Literals.XEXPRESSION));
    }

    @Test
    void failsIfTheGeneratedCodeOfAReferencedPackageIsNotOnTheClassPath() {
        addReference(holder, "component", Pcm_mockupPackage.Literals.COMPONENT);
        registry.put(source.getNsURI(), source);
        registry.put(Pcm_mockupPackage.eNS_URI, Pcm_mockupPackage.eINSTANCE);
        TypeRegistry typeRegistry = new TypeRegistry(URI.createURI("test:/types"));

        IllegalStateException exception =
                assertThrows(
                        IllegalStateException.class,
                        () -> initialize(typeRegistry, name -> name.startsWith("org.eclipse.emf.")));

        assertTrue(exception.getMessage().contains(Pcm_mockupPackage.eNS_URI));
    }

    private void initialize(TypeRegistry typeRegistry, Predicate<String> isOnClassPath) {
        new GeneratorBackedSourceTypeRegistryInitialization()
                .initialize(
                        typeRegistry,
                        registry,
                        new FakeTypeReferenceBuilder(isOnClassPath),
                        new ResourceSetImpl());
    }

    private static EPackage createPackage(String name, String nsUri) {
        EPackage ePackage = EcoreFactory.eINSTANCE.createEPackage();
        ePackage.setName(name);
        ePackage.setNsPrefix(name);
        ePackage.setNsURI(nsUri);
        return ePackage;
    }

    private static EClass createClass(EPackage ePackage, String name) {
        EClass eClass = EcoreFactory.eINSTANCE.createEClass();
        eClass.setName(name);
        ePackage.getEClassifiers().add(eClass);
        return eClass;
    }

    private static void addReference(EClass owner, String name, EClass target) {
        EReference reference = EcoreFactory.eINSTANCE.createEReference();
        reference.setName(name);
        reference.setEType(target);
        owner.getEStructuralFeatures().add(reference);
    }

    /** Resolves only the types that are on the simulated class path of the project. */
    private static class FakeTypeReferenceBuilder extends JvmTypeReferenceBuilder {
        private final Predicate<String> isOnClassPath;
        private final Map<String, JvmGenericType> types = new HashMap<>();

        FakeTypeReferenceBuilder(Predicate<String> isOnClassPath) {
            this.isOnClassPath = isOnClassPath;
        }

        @Override
        public JvmTypeReference typeRef(String typeName, JvmTypeReference... typeArgs) {
            return reference(isOnClassPath.test(typeName) ? getType(typeName) : null);
        }

        @Override
        public JvmTypeReference typeRef(Class<?> type, JvmTypeReference... typeArgs) {
            return reference(getType(type.getName()));
        }

        @Override
        public JvmTypeReference typeRef(JvmType type, JvmTypeReference... typeArgs) {
            return reference(type);
        }

        private JvmGenericType getType(String name) {
            return types.computeIfAbsent(
                    name,
                    key -> {
                        JvmGenericType type = TypesFactory.eINSTANCE.createJvmGenericType();
                        int lastDot = key.lastIndexOf('.');
                        type.setPackageName(key.substring(0, Math.max(lastDot, 0)));
                        type.setSimpleName(key.substring(lastDot + 1));
                        return type;
                    });
        }

        private static JvmTypeReference reference(JvmType type) {
            var reference = TypesFactory.eINSTANCE.createJvmParameterizedTypeReference();
            reference.setType(type);
            return reference;
        }
    }
}
