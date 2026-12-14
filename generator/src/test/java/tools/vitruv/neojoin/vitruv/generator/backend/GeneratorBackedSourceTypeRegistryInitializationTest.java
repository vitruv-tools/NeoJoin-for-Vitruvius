package tools.vitruv.neojoin.vitruv.generator.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.eclipse.emf.common.util.URI;
import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EcoreFactory;
import org.eclipse.emf.ecore.impl.EPackageRegistryImpl;
import org.eclipse.emf.ecore.plugin.EcorePlugin;
import org.eclipse.emf.ecore.resource.impl.ResourceSetImpl;
import org.eclipse.xtext.common.types.JvmGenericType;
import org.eclipse.xtext.common.types.JvmParameterizedTypeReference;
import org.eclipse.xtext.common.types.JvmType;
import org.eclipse.xtext.common.types.JvmTypeReference;
import org.eclipse.xtext.common.types.TypesFactory;
import org.eclipse.xtext.xbase.jvmmodel.JvmTypeReferenceBuilder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import pcm_mockup.Pcm_mockupPackage;

import tools.vitruv.neojoin.jvmmodel.TypeRegistry;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

/**
 * The source package of these tests has no genmodel and refers to the class {@code Component} of
 * {@code pcm_mockup}, whose genmodel is registered by the {@code plugin.xml} of the test
 * meta-models. The fake type reference builder decides which generated classes the project sees.
 */
class GeneratorBackedSourceTypeRegistryInitializationTest {
    private static final String PCM_MOCKUP_JAVA_PACKAGE = "pcm_mockup.";

    private EPackage source;
    private EClass holder;
    private EPackage.Registry registry;

    @BeforeAll
    static void registerGenModels() {
        // makes the genmodel locations of the plugin.xml files on the class path known
        EcorePlugin.ExtensionProcessor.process(null);
    }

    private void createSourcePackage() {
        source = EcoreFactory.eINSTANCE.createEPackage();
        source.setName("source");
        source.setNsURI("http://example.org/source");
        source.setNsPrefix("source");

        holder = EcoreFactory.eINSTANCE.createEClass();
        holder.setName("Holder");
        EReference component = EcoreFactory.eINSTANCE.createEReference();
        component.setName("component");
        component.setEType(Pcm_mockupPackage.Literals.COMPONENT);
        holder.getEStructuralFeatures().add(component);
        source.getEClassifiers().add(holder);

        registry = new EPackageRegistryImpl();
        registry.put(source.getNsURI(), source);
        registry.put(Pcm_mockupPackage.eNS_URI, Pcm_mockupPackage.eINSTANCE);
    }

    @Test
    void referencesGeneratedClassesThatTheProjectSees() {
        createSourcePackage();
        TypeRegistry typeRegistry = initialize(name -> name.startsWith(PCM_MOCKUP_JAVA_PACKAGE));

        JvmGenericType componentType = typeRegistry.getClass(Pcm_mockupPackage.Literals.COMPONENT);
        assertNotNull(componentType);
        assertEquals(PCM_MOCKUP_JAVA_PACKAGE + "Component", componentType.getQualifiedName());
        assertFalse(typeRegistry.getContents().contains(componentType));

        JvmGenericType holderType = typeRegistry.getClass(holder);
        assertNotNull(holderType);
        assertTrue(typeRegistry.getContents().contains(holderType));
    }

    /**
     * NeoJoin's AST has no genmodel and refers to Xbase, whose generated classes are on the class
     * path of the build plugin but not of the project (vitruv-tools/NeoJoin-for-Vitruvius#34).
     */
    @Test
    void infersPackageWithGenModelThatAnInferredPackageNeedsIfTheProjectDoesNotSeeItsClasses() {
        createSourcePackage();
        TypeRegistry typeRegistry = initialize(name -> false);

        JvmGenericType componentType = typeRegistry.getClass(Pcm_mockupPackage.Literals.COMPONENT);
        assertNotNull(componentType);
        assertTrue(typeRegistry.getContents().contains(componentType));
        assertNotNull(typeRegistry.getClass(holder));
    }

    private TypeRegistry initialize(Predicate<String> onClassPath) {
        TypeRegistry typeRegistry = new TypeRegistry(URI.createURI("test:/types"));
        new GeneratorBackedSourceTypeRegistryInitialization()
                .initialize(
                        typeRegistry,
                        registry,
                        new FakeTypeReferenceBuilder(onClassPath),
                        new ResourceSetImpl());
        return typeRegistry;
    }

    /**
     * Resolves a type name only if it is on the simulated class path of the project, as the real
     * builder does with the class path of the project that the Xtext build compiles.
     */
    private static final class FakeTypeReferenceBuilder extends JvmTypeReferenceBuilder {
        private final Predicate<String> onClassPath;
        private final Map<String, JvmGenericType> types = new HashMap<>();

        FakeTypeReferenceBuilder(Predicate<String> onClassPath) {
            this.onClassPath = onClassPath;
        }

        @Override
        public JvmTypeReference typeRef(String typeName, JvmTypeReference... typeArgs) {
            return reference(onClassPath.test(typeName) ? type(typeName) : null);
        }

        @Override
        public JvmTypeReference typeRef(Class<?> type, JvmTypeReference... typeArgs) {
            return reference(type(type.getName()));
        }

        @Override
        public JvmTypeReference typeRef(JvmType type, JvmTypeReference... typeArgs) {
            return reference(type);
        }

        private JvmGenericType type(String qualifiedName) {
            return types.computeIfAbsent(
                    qualifiedName,
                    name -> {
                        JvmGenericType type = TypesFactory.eINSTANCE.createJvmGenericType();
                        // primitive types (for example int) have no package
                        int lastDot = name.lastIndexOf('.');
                        if (lastDot >= 0) {
                            type.setPackageName(name.substring(0, lastDot));
                        }
                        type.setSimpleName(name.substring(lastDot + 1));
                        return type;
                    });
        }

        private static JvmTypeReference reference(JvmType type) {
            JvmParameterizedTypeReference reference =
                    TypesFactory.eINSTANCE.createJvmParameterizedTypeReference();
            reference.setType(type);
            return reference;
        }
    }
}
