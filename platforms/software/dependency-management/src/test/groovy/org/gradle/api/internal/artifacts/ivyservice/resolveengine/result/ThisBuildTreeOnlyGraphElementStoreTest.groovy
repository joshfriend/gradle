/*
 * Copyright 2026 the original author or authors.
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

package org.gradle.api.internal.artifacts.ivyservice.resolveengine.result

import org.gradle.api.internal.artifacts.DefaultModuleIdentifier
import org.gradle.api.internal.artifacts.DefaultModuleVersionIdentifier
import org.gradle.internal.component.external.model.DefaultModuleComponentIdentifier
import org.gradle.internal.component.external.model.ImmutableCapabilities
import org.gradle.internal.component.model.ComponentGraphResolveMetadata
import org.gradle.internal.component.model.ComponentGraphResolveState
import org.gradle.internal.component.model.VariantGraphResolveMetadata
import org.gradle.internal.component.model.VariantGraphResolveState
import org.gradle.util.AttributeTestUtil
import spock.lang.Specification

class ThisBuildTreeOnlyGraphElementStoreTest extends Specification {

    def store = new ThisBuildTreeOnlyGraphElementStore()

    def componentId = DefaultModuleComponentIdentifier.newId(DefaultModuleIdentifier.newId("org", "lib"), "1.0")
    def moduleVersionId = DefaultModuleVersionIdentifier.newId(DefaultModuleIdentifier.newId("org", "lib"), "1.0")
    def attributes = AttributeTestUtil.attributes(["org.foo": "v1"])
    def capabilities = ImmutableCapabilities.EMPTY

    def "stored component and variant are read through to the live state"() {
        def component = component(12)
        def variant = variant(34)

        when:
        def componentRef = store.getComponent(store.storeComponentReference(component))
        def variantRef = store.getVariant(store.storeVariantReference(variant))

        then:
        componentRef.id == componentId
        componentRef.moduleVersionId == moduleVersionId
        variantRef.name == "runtimeElements"
        variantRef.attributes == attributes
        variantRef.capabilities == capabilities
    }

    def "discarding project state keeps stored references readable without touching the live state"() {
        def component = component(12)
        def variant = variant(34)
        store.storeComponentReference(component)
        store.storeVariantReference(variant)

        store.discardAll()

        when:
        def componentRef = store.getComponent(12)
        def variantRef = store.getVariant(34)

        then:
        componentRef.id == componentId
        componentRef.moduleVersionId == moduleVersionId
        variantRef.name == "runtimeElements"
        variantRef.attributes == attributes
        variantRef.capabilities == capabilities
        0 * component._
        0 * variant._
    }

    def "discarding project state is idempotent"() {
        store.storeComponentReference(component(12))
        store.storeVariantReference(variant(34))

        when:
        store.discardAll()
        store.discardAll()

        then:
        store.getComponent(12).id == componentId
        store.getVariant(34).name == "runtimeElements"
    }

    def "references stored after project state is discarded are read through to the live state"() {
        store.discardAll()
        def component = component(56)

        when:
        def componentRef = store.getComponent(store.storeComponentReference(component))

        then:
        componentRef.id == componentId
    }

    def "fails to store adhoc component"() {
        def component = Mock(ComponentGraphResolveState) {
            isAdHoc() >> true
        }

        when:
        store.storeComponentReference(component)

        then:
        thrown(IllegalArgumentException)
    }

    def "fails to look up unknown references"() {
        when:
        store.getComponent(99)

        then:
        thrown(IllegalStateException)

        when:
        store.getVariant(99)

        then:
        thrown(IllegalStateException)
    }

    private ComponentGraphResolveState component(long instanceId) {
        def metadata = Stub(ComponentGraphResolveMetadata) {
            getModuleVersionId() >> moduleVersionId
        }
        return Mock(ComponentGraphResolveState) {
            isAdHoc() >> false
            getInstanceId() >> instanceId
            getId() >> componentId
            getMetadata() >> metadata
        }
    }

    private VariantGraphResolveState variant(long instanceId) {
        def metadata = Stub(VariantGraphResolveMetadata) {
            getName() >> "runtimeElements"
            getAttributes() >> attributes
            getCapabilities() >> capabilities
        }
        return Mock(VariantGraphResolveState) {
            getInstanceId() >> instanceId
            getMetadata() >> metadata
        }
    }
}
