package dev.krishnabuilds.fitness.ai

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class InviteLinkTest {

    @Test fun `finds the link in a pasted chat message`() {
        val msg = "Join me for AI meal and workout plans in the fitness app. Install the app, then open this link for the steps:\n" +
            "https://fitness-ai-proxy.someone.workers.dev/join/AB2C-D3EF-GH4J"
        assertThat(InviteLink.parse(msg)).isEqualTo(InviteLink("https://fitness-ai-proxy.someone.workers.dev", "AB2C-D3EF-GH4J"))
    }

    @Test fun `codes are read in any case and with or without dashes`() {
        assertThat(InviteLink.parse("https://p.example/join/ab2cd3efgh4j")!!.code).isEqualTo("AB2CD3EFGH4J")
    }

    @Test fun `a bare code needs a known proxy`() {
        assertThat(InviteLink.parse("AB2C-D3EF-GH4J")).isNull()
        assertThat(InviteLink.parse(" ab2c-d3ef-gh4j ", knownUrl = "https://p.example/")).isEqualTo(InviteLink("https://p.example", "AB2C-D3EF-GH4J"))
        assertThat(InviteLink.parse("AB2C-D3EF-GH4J", knownUrl = "http://p.example")).isNull()
    }

    @Test fun `plain http and other text are not invites`() {
        assertThat(InviteLink.parse("http://p.example/join/AB2C-D3EF-GH4J")).isNull()
        assertThat(InviteLink.parse("hello there")).isNull()
        assertThat(InviteLink.parse("https://p.example/join/SHORT")).isNull()
    }
}
