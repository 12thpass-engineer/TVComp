package com.example.tvremote

import org.junit.Assert.assertEquals
import org.junit.Test

class RdpDisconnectClassifierTest {
    @Test
    fun `user logoff after active session returns CLEAN_LOGOFF even though auth succeeded earlier`() {
        val outcome = RdpDisconnectClassifier.classifyStateEvent(
            state = "ConnectionFailure",
            errorString = "ERRINFO_LOGOFF_BY_USER [0x0001000C]",
            didAuthenticate = true,
            everConnected = true,
        )

        assertEquals(RdpDisconnectOutcome.CLEAN_LOGOFF, outcome)
    }

    @Test
    fun `disconnected state always returns CLEAN_LOGOFF`() {
        val outcome = RdpDisconnectClassifier.classifyStateEvent(
            state = "Disconnected",
            errorString = "",
            didAuthenticate = true,
            everConnected = true,
        )

        assertEquals(RdpDisconnectOutcome.CLEAN_LOGOFF, outcome)
    }

    @Test
    fun `rpc initiated logoff or user disconnect returns CLEAN_LOGOFF`() {
        val rpcLogoff = RdpDisconnectClassifier.classifyStateEvent(
            state = "ConnectionFailure",
            errorString = "ERRINFO_RPC_INITIATED_LOGOFF [0x00010002]",
            didAuthenticate = true,
            everConnected = true,
        )
        val rpcUserDisconnect = RdpDisconnectClassifier.classifyStateEvent(
            state = "ConnectionFailure",
            errorString = "ERRINFO_RPC_INITIATED_DISCONNECT_BY_USER [0x0001000B]",
            didAuthenticate = true,
            everConnected = true,
        )

        assertEquals(RdpDisconnectOutcome.CLEAN_LOGOFF, rpcLogoff)
        assertEquals(RdpDisconnectOutcome.CLEAN_LOGOFF, rpcUserDisconnect)
    }

    @Test
    fun `blank or none error after session was connected treats disconnect as CLEAN_LOGOFF`() {
        val blank = RdpDisconnectClassifier.classifyStateEvent(
            state = "ConnectionFailure",
            errorString = "",
            didAuthenticate = true,
            everConnected = true,
        )
        val none = RdpDisconnectClassifier.classifyStateEvent(
            state = "ConnectionFailure",
            errorString = "ERRINFO_NONE [0x00000000]",
            didAuthenticate = true,
            everConnected = true,
        )

        assertEquals(RdpDisconnectOutcome.CLEAN_LOGOFF, blank)
        assertEquals(RdpDisconnectOutcome.CLEAN_LOGOFF, none)
    }

    @Test
    fun `network drop after session was connected is CONNECTION_ERROR not AUTH_FAILURE`() {
        val outcome = RdpDisconnectClassifier.classifyStateEvent(
            state = "ConnectionFailure",
            errorString = "ERRINFO_GRAPHICS_SUBSYSTEM_FAILED",
            didAuthenticate = true,
            everConnected = true,
        )

        assertEquals(RdpDisconnectOutcome.CONNECTION_ERROR, outcome)
    }

    @Test
    fun `wrong password during initial connection before desktop ready returns AUTH_FAILURE`() {
        val credssp = RdpDisconnectClassifier.classifyStateEvent(
            state = "ConnectionFailure",
            errorString = "ERRCONNECT_AUTHENTICATION_FAILED [0x00020009]",
            didAuthenticate = true,
            everConnected = false,
        )
        val emptyPostAuth = RdpDisconnectClassifier.classifyStateEvent(
            state = "ConnectionFailure",
            errorString = "",
            didAuthenticate = true,
            everConnected = false,
        )

        assertEquals(RdpDisconnectOutcome.AUTH_FAILURE, credssp)
        assertEquals(RdpDisconnectOutcome.AUTH_FAILURE, emptyPostAuth)
    }

    @Test
    fun `unreachable host before connection established returns CONNECTION_ERROR`() {
        val outcome = RdpDisconnectClassifier.classifyStateEvent(
            state = "ConnectionFailure",
            errorString = "ERRCONNECT_CONNECT_FAILED [0x00020006]",
            didAuthenticate = false,
            everConnected = false,
        )

        assertEquals(RdpDisconnectOutcome.CONNECTION_ERROR, outcome)
    }
}
