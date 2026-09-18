/*
 * Copyright 2013 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.gradle.api.internal.artifacts.ivyservice.resolveengine.result;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.gradle.api.artifacts.ModuleVersionIdentifier;
import org.gradle.api.artifacts.component.ComponentIdentifier;
import org.gradle.api.internal.attributes.ImmutableAttributes;
import org.gradle.api.internal.project.HoldsProjectState;
import org.gradle.internal.component.external.model.ImmutableCapabilities;
import org.gradle.internal.component.model.ComponentGraphResolveState;
import org.gradle.internal.component.model.VariantGraphResolveState;
import org.gradle.internal.service.scopes.Scope;
import org.gradle.internal.service.scopes.ServiceScope;

/**
 * Stores references to graph elements (components and variants) that are
 * referenced in serialized resolution results.
 * <p>
 * While projects are alive, the live {@link ComponentGraphResolveState} and {@link VariantGraphResolveState}
 * instances are stored directly, as this is cheap. When project state is discarded (for example after the
 * configuration cache entry has been stored), the live references are replaced with snapshots of the data
 * needed to deserialize resolution results. This releases the project model while keeping previously
 * produced results readable, since build operation listeners may consume resolution results asynchronously,
 * after the project state has been discarded.
 */
@ServiceScope(Scope.BuildTree.class)
public class ThisBuildTreeOnlyGraphElementStore implements HoldsProjectState {

    /**
     * The subset of component state required to deserialize a component result.
     */
    public interface ComponentReference {
        ComponentIdentifier getId();

        ModuleVersionIdentifier getModuleVersionId();
    }

    /**
     * The subset of variant state required to deserialize a variant result.
     */
    public interface VariantReference {
        String getName();

        ImmutableAttributes getAttributes();

        ImmutableCapabilities getCapabilities();
    }

    private final Long2ObjectMap<ComponentReference> components = Long2ObjectMaps.synchronize(new Long2ObjectOpenHashMap<>());
    private final Long2ObjectMap<VariantReference> variants = Long2ObjectMaps.synchronize(new Long2ObjectOpenHashMap<>());

    /**
     * Stores a reference to the given component if it does not already exist,
     * returning an ID that can be used to retrieve the component later.
     */
    public long storeComponentReference(ComponentGraphResolveState component) {
        if (component.isAdHoc()) {
            throw new IllegalArgumentException("Cannot store adhoc component in this build tree only store.");
        }

        long instanceId = component.getInstanceId();
        components.putIfAbsent(instanceId, new LiveComponentReference(component));
        return instanceId;
    }

    /**
     * Returns the component with the given ID originally stored by
     * {@link #storeComponentReference(ComponentGraphResolveState)}.
     *
     * @throws IllegalStateException if no component with the given ID was stored.
     */
    public ComponentReference getComponent(long componentReferenceId) {
        ComponentReference component = components.get(componentReferenceId);
        if (component == null) {
            throw new IllegalStateException("No component with id " + componentReferenceId + " found.");
        }
        return component;
    }

    /**
     * Stores a reference to the given variant if it does not already exist,
     * returning an ID that can be used to retrieve the variant later.
     */
    public long storeVariantReference(VariantGraphResolveState variant) {
        long instanceId = variant.getInstanceId();
        variants.putIfAbsent(instanceId, new LiveVariantReference(variant));
        return instanceId;
    }

    /**
     * Returns the variant with the given ID originally stored by
     * {@link #storeVariantReference(VariantGraphResolveState)}.
     *
     * @throws IllegalStateException if no variant with the given ID was stored.
     */
    public VariantReference getVariant(long variantReferenceId) {
        VariantReference variant = variants.get(variantReferenceId);
        if (variant == null) {
            throw new IllegalStateException("No variant with id " + variantReferenceId + " found.");
        }
        return variant;
    }

    /**
     * Replaces all live references with snapshots, releasing the referenced
     * resolve state and, transitively, the project model it belongs to.
     */
    @Override
    public void discardAll() {
        components.replaceAll((id, component) -> SnapshotComponentReference.of(component));
        variants.replaceAll((id, variant) -> SnapshotVariantReference.of(variant));
    }

    private static class LiveComponentReference implements ComponentReference {
        private final ComponentGraphResolveState component;

        LiveComponentReference(ComponentGraphResolveState component) {
            this.component = component;
        }

        @Override
        public ComponentIdentifier getId() {
            return component.getId();
        }

        @Override
        public ModuleVersionIdentifier getModuleVersionId() {
            return component.getMetadata().getModuleVersionId();
        }
    }

    private static class SnapshotComponentReference implements ComponentReference {
        private final ComponentIdentifier id;
        private final ModuleVersionIdentifier moduleVersionId;

        static ComponentReference of(ComponentReference component) {
            if (component instanceof SnapshotComponentReference) {
                return component;
            }
            return new SnapshotComponentReference(component.getId(), component.getModuleVersionId());
        }

        private SnapshotComponentReference(ComponentIdentifier id, ModuleVersionIdentifier moduleVersionId) {
            this.id = id;
            this.moduleVersionId = moduleVersionId;
        }

        @Override
        public ComponentIdentifier getId() {
            return id;
        }

        @Override
        public ModuleVersionIdentifier getModuleVersionId() {
            return moduleVersionId;
        }
    }

    private static class LiveVariantReference implements VariantReference {
        private final VariantGraphResolveState variant;

        LiveVariantReference(VariantGraphResolveState variant) {
            this.variant = variant;
        }

        @Override
        public String getName() {
            return variant.getMetadata().getName();
        }

        @Override
        public ImmutableAttributes getAttributes() {
            return variant.getMetadata().getAttributes();
        }

        @Override
        public ImmutableCapabilities getCapabilities() {
            return variant.getMetadata().getCapabilities();
        }
    }

    private static class SnapshotVariantReference implements VariantReference {
        private final String name;
        private final ImmutableAttributes attributes;
        private final ImmutableCapabilities capabilities;

        static VariantReference of(VariantReference variant) {
            if (variant instanceof SnapshotVariantReference) {
                return variant;
            }
            return new SnapshotVariantReference(variant.getName(), variant.getAttributes(), variant.getCapabilities());
        }

        private SnapshotVariantReference(String name, ImmutableAttributes attributes, ImmutableCapabilities capabilities) {
            this.name = name;
            this.attributes = attributes;
            this.capabilities = capabilities;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public ImmutableAttributes getAttributes() {
            return attributes;
        }

        @Override
        public ImmutableCapabilities getCapabilities() {
            return capabilities;
        }
    }
}
