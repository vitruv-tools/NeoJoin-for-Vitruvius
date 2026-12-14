package tools.vitruv.neojoin.vitruv.generator.backend;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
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

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Registers the types of the source meta-models for Xbase expressions: the classes of a package
 * with a genmodel reference its generated Java code on the class path of the project, the classes
 * of every other package are inferred by the {@link SourceModelInferrer}.
 *
 * <p>A package is inferred as well if an inferred package refers to one of its classes whose
 * generated code the project does not see. The package registry holds such packages, for example
 * NeoJoin's own AST (no genmodel) and the Xbase packages that it refers to, which come from the
 * class path of the build plugin and not from the project. Without inferring them, the inferrer
 * fails on a type it does not know.
 */
public class GeneratorBackedSourceTypeRegistryInitialization
        implements SourceTypeRegistryInitialization {
    @Override
    public void initialize(
            @NonNull TypeRegistry typeRegistry,
            EPackage.@NonNull Registry registry,
            @NonNull JvmTypeReferenceBuilder typeReferenceBuilder,
            @NonNull ResourceSet resourceSet) {
        Map<EPackage, GeneratedTypes> generated = new LinkedHashMap<>();
        Set<EPackage> inferred = new LinkedHashSet<>();

        for (EPackage ePackage : EMFUtils.collectAvailablePackages(registry)) {
            Metamodel metamodel = Metamodel.load(ePackage, resourceSet);

            if (metamodel == null) {
                inferred.add(ePackage);
            } else {
                generated.put(ePackage, GeneratedTypes.resolve(metamodel, typeReferenceBuilder));
            }
        }

        inferPackagesWithUnresolvedTypes(generated, inferred);

        generated.values().forEach(types -> types.register(typeRegistry));

        if (!inferred.isEmpty()) {
            new SourceModelInferrer(typeRegistry, inferred, typeReferenceBuilder).infer();
        }
    }

    /**
     * Moves every package from {@code generated} to {@code inferred} that an inferred package
     * refers to with a class or enum that has no generated type, until no such package is left.
     */
    private static void inferPackagesWithUnresolvedTypes(
            Map<EPackage, GeneratedTypes> generated, Set<EPackage> inferred) {
        Deque<EPackage> pending = new ArrayDeque<>(inferred);

        while (!pending.isEmpty()) {
            for (EClassifier referenced : getReferencedClassifiers(pending.pop())) {
                EPackage ePackage = referenced.getEPackage();
                GeneratedTypes types = generated.get(ePackage);

                if (types != null && !types.isResolved(referenced)) {
                    generated.remove(ePackage);
                    inferred.add(ePackage);
                    pending.push(ePackage);
                }
            }
        }
    }

    /**
     * Returns the classes and enums that the inferrer needs a type for when it infers the given
     * package: the types of all (also inherited) references and enum attributes of its classes.
     */
    private static Set<EClassifier> getReferencedClassifiers(EPackage ePackage) {
        Set<EClassifier> result = new LinkedHashSet<>();

        for (EClassifier eClassifier : ePackage.getEClassifiers()) {
            if (eClassifier instanceof EClass eClass) {
                for (EStructuralFeature feature : eClass.getEAllStructuralFeatures()) {
                    // other attributes are typed by their instance class
                    if (feature instanceof EReference reference) {
                        result.add(reference.getEReferenceType());
                    } else if (feature.getEType() instanceof EEnum eEnum) {
                        result.add(eEnum);
                    }
                }
            }
        }

        return result;
    }

    /** The generated Java types of the classes and enums of a package that the project sees. */
    private record GeneratedTypes(
            Map<EClass, JvmGenericType> classes, Map<EEnum, JvmEnumerationType> enums) {

        static GeneratedTypes resolve(
                Metamodel metamodel, JvmTypeReferenceBuilder typeReferenceBuilder) {
            Map<EClass, JvmGenericType> classes = new LinkedHashMap<>();
            Map<EEnum, JvmEnumerationType> enums = new LinkedHashMap<>();

            for (EClassifier eClassifier : metamodel.ePackage().getEClassifiers()) {
                switch (eClassifier) {
                    case EClass eClass -> {
                        String typeName = metamodel.getGenClass(eClass).getQualifiedInterfaceName();
                        JvmType type = typeReferenceBuilder.typeRef(typeName).getType();
                        if (type instanceof JvmGenericType genericType) {
                            classes.put(eClass, genericType);
                        }
                    }
                    case EEnum eEnum -> {
                        String typeName =
                                metamodel.getGenEnum(eEnum).getQualifiedInstanceClassName();
                        JvmType type = typeReferenceBuilder.typeRef(typeName).getType();
                        if (type instanceof JvmEnumerationType enumerationType) {
                            enums.put(eEnum, enumerationType);
                        }
                    }
                    default -> {
                        // data types are typed by their instance class
                    }
                }
            }

            return new GeneratedTypes(classes, enums);
        }

        boolean isResolved(EClassifier eClassifier) {
            return classes.containsKey(eClassifier) || enums.containsKey(eClassifier);
        }

        void register(TypeRegistry typeRegistry) {
            classes.forEach(typeRegistry::referenceClass);
            enums.forEach(typeRegistry::referenceEnum);
        }
    }
}
