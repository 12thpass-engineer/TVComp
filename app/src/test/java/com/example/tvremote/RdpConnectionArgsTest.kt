package com.example.tvremote

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RdpConnectionArgsTest {
    @Test
    fun buildEnablesDefaultTvAudioRedirection() {
        val args = RdpConnectionArgs.build(
            host = "10.0.0.122",
            port = 3389,
            username = ".\\administrator",
            width = 1920,
            height = 1080,
        )
        assertArrayEquals(
            arrayOf(
                "tvremote",
                "/v:10.0.0.122:3389",
                "/u:.\\administrator",
                "/size:1920x1080",
                "/bpp:32",
                "/gfx",
                "/network:auto",
                "/sec:rdp:off",
                "-clipboard",
                "/audio-mode:0",
                "/sound",
                "/log-level:ERROR",
            ),
            args,
        )
    }

    @Test
    fun buildWrapsIpv6HostAndAllowsDisablingAudio() {
        val args = RdpConnectionArgs.build(
            host = "fe80::1",
            port = 3390,
            username = "sumit",
            width = 1280,
            height = 720,
            redirectAudioToTv = false,
        )
        assertTrue(args.contains("/v:[fe80::1]:3390"))
        assertFalse(args.contains("/audio-mode:0"))
        assertFalse(args.contains("/sound"))
    }
}
