package tools.vitruv.neojoin.vitruv.generator.backend;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EcorePackage;
import org.eclipse.emf.ecore.impl.EPackageImpl;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.xtext.common.types.JvmEnumerationType;
import org.eclipse.xtext.common.types.JvmGenericType;
import org.eclipse.xtext.common.types.JvmType;
import org.eclipse.xtext.xbase.jvmmodel.JvmTypeReferenceBuilder;
import org.jspecify.annotations.NonNull;

import tools.vitruv.neojoin.common.EMFUtils;
import tools.vitruv.neojoin.jvmmodel.SourceModelInferrer;
import tools.vitruv.neojoin.jvmmodel.SourceTypeRegistryInitialization;
import tools.vitruv.neojoin.jvmmodel.TypeRegistry;
import tools.vitruv.neojoin.vitruv.generator.tools.Metamodel;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Creates the types of the source meta-models of the queries.
 *
 * <p>Only the packages whose code the project can see get types: the packages of the global
 * registry whose generated code is on the class path of the project, the dynamic packages (they
 * have no code), and Ecore, plus the packages that these refer to (through super types and feature
 * types), including all sub packages. The global registry also holds packages whose code is on the
 * class path of the build plugin and not of the project, for example NeoJoin's own AST, Xbase or
 * GenModel. Types for them would make the build depend on which libraries the project happens to
 * have. The packages are not selected by the imports of the queries: the registry is built once
 * per resource set, and the xtext-maven-plugin has loaded only the first query at that time.
 *
 * <p>For a package with a registered genmodel, the types are the generated classes and enums of
 * the project. They must be on the class path of the project. The types of all other packages are
 * inferred from the meta-model.
 */
public class GeneratorBackedSourceTypeRegistryInitialization
        implements SourceTypeRegistryInitialization {
    @Override
    public void initialize(
            @NonNull TypeRegistry typeRegistry,
            EPackage.@NonNull Registry registry,
            @NonNull JvmTypeReferenceBuilder typeReferenceBuilder,
            @NonNull ResourceSet resourceSet) {
        Set<EPackage> visible = collectVisiblePackages(registry, typeReferenceBuilder);
        Set<EPackage> remaining = new LinkedHashSet<>();

        for (EPackage ePackage : collectReachablePackages(visible)) {
            Metamodel metamodel = Metamodel.load(ePackage, resourceSet);

            if (metamodel == null) {
                remaining.add(ePackage);
                continue;
            }

            checkGeneratedCodeAvailable(ePackage, typeReferenceBuilder);
            registerGeneratedTypes(metamodel, typeRegistry, typeReferenceBuilder);
        }

        if (!remaining.isEmpty()) {
            new SourceModelInferrer(typeRegistry, remaining, typeReferenceBuilder).infer();
        }
    }

    private Set<EPackage> collectVisiblePackages(
            EPackage.Registry registry, JvmTypeReferenceBuilder typeReferenceBuilder) {
        Set<EPackage> candidates = EMFUtils.collectAvailablePackages(registry);
        // queries can always use Ecore
        candidates.add(EcorePackage.eINSTANCE);

        Set<EPackage> visible = new LinkedHashSet<>();
        for (EPackage ePackage : candidates) {
            if (isCodeVisible(ePackage, typeReferenceBuilder)) {
                visible.add(ePackage);
            }
        }

        return visible;
    }

    /**
     * Returns whether the project can see the code of the package: the class of the registered
     * package instance (the generated package implementation) resolves on the class path of the
     * project. A dynamic package has no code. The genmodel is not used here because {@link
     * Metamodel#load} names the package interface of a sub package without the base package of its
     * genmodel.
     */
    private boolean isCodeVisible(EPackage ePackage, JvmTypeReferenceBuilder typeReferenceBuilder) {
        if (ePackage.getClass() == EPackageImpl.class) {
            return true;
        }

        String className = ePackage.getClass().getName();
        return typeReferenceBuilder.typeRef(className).getType() instanceof JvmGenericType;
    }

    private Set<EPackage> collectReachablePackages(Set<EPackage> seeds) {
        Set<EPackage> reachable = new LinkedHashSet<>();
        for (EPackage root : EMFUtils.getReferencedRootPackages(seeds)) {
            EMFUtils.getAllEPackages(root).forEach(reachable::add);
        }

        return reachable;
    }

    /**
     * Fails if the code of a package with a registered genmodel is not on the class path of the
     * project. Otherwise its generated classes would be skipped silently and the failure would show
     * up later, as an "unknown reference type" during inference or as expressions without a
     * meta-model type.
     */
    private void checkGeneratedCodeAvailable(
            EPackage ePackage, JvmTypeReferenceBuilder typeReferenceBuilder) {
        if (!isCodeVisible(ePackage, typeReferenceBuilder)) {
            throw new IllegalStateException(
                    ("The generated code of the meta-model %s (%s) is not on the class path of"
                                    + " the project: add the project or library that contains it as"
                                    + " a dependency")
                            .formatted(ePackage.getNsURI(), ePackage.getClass().getName()));
        }
    }

    private void registerGeneratedTypes(
            Metamodel metamodel,
            TypeRegistry typeRegistry,
            JvmTypeReferenceBuilder typeReferenceBuilder) {
        for (EClassifier eClassifier : metamodel.ePackage().getEClassifiers()) {
            switch (eClassifier) {
                case EClass eClass -> {
                    String typeName = metamodel.getGenClass(eClass).getQualifiedInterfaceName();
                    JvmType type = typeReferenceBuilder.typeRef(typeName).getType();
                    if (type instanceof JvmGenericType genericType) {
                        typeRegistry.referenceClass(eClass, genericType);
                    }
                }
                case EEnum eEnum -> {
                    String typeName =
                            metamodel.getGenEnum(eEnum).getQualifiedInstanceClassName();
                    JvmType type = typeReferenceBuilder.typeRef(typeName).getType();
                    if (type instanceof JvmEnumerationType enumerationType) {
                        typeRegistry.referenceEnum(eEnum, enumerationType);
                    }
                }
                default -> {
                    // data types are typed by their instance class
                }
            }
        }
    }
}
