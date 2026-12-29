package io.github._16kush.idemcheck.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class RequestContextTest {

    @Test
    void theIdIsSetInsideAndClearedAfter() throws Exception {
        assertThat(RequestContext.call(3, RequestContext::currentId)).isEqualTo(3);
        assertThat(RequestContext.currentId()).isEqualTo(RequestContext.NONE);
    }

    @Test
    void nestedCallsRestoreTheOuterId() throws Exception {
        int afterInner = RequestContext.call(1, () -> {
            RequestContext.call(2, RequestContext::currentId);
            return RequestContext.currentId();
        });
        assertThat(afterInner).isEqualTo(1);
    }

    @Test
    void theIdIsClearedWhenWorkThrows() {
        assertThatThrownBy(() -> RequestContext.call(5, () -> {
            throw new IllegalStateException("boom");
        })).hasMessage("boom");
        assertThat(RequestContext.currentId()).isEqualTo(RequestContext.NONE);
    }
}
