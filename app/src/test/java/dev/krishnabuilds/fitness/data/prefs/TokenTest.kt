package dev.krishnabuilds.fitness.data.prefs

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TokenTest {
    @Test fun `new tokens match the proxy's format and are unique`() {
        val a = AiSettingsStore.newToken()
        val b = AiSettingsStore.newToken()
        assertThat(a).hasLength(43)
        assertThat(AiSettingsStore.TOKEN_PATTERN.matches(a)).isTrue()
        assertThat(a).isNotEqualTo(b)
    }

    @Test fun `hash is lowercase sha-256 hex, as the proxy computes it`() {
        assertThat(AiSettingsStore.sha256Hex("abc")).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
    }
}
