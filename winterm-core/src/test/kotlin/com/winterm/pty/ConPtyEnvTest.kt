package com.winterm.pty

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ConPtyEnvTest {
    @Test
    fun `nativeStartWithEnv passes custom unicode environment variables to ConPTY child`() {
        val output = StringBuilder()
        val done = CountDownLatch(1)
        val marker = "AGENTMANAGER_ENV_OK_98765"

        val env = LinkedHashMap<String, String>(System.getenv())
        env["AGENTMANAGER_TEST_MARKER"] = marker

        val pty = ConPtyProcess(
            commandLine = "cmd.exe /c echo %AGENTMANAGER_TEST_MARKER%",
            workingDirectory = System.getProperty("user.dir"),
            environment = env,
            initialCols = 120,
            initialRows = 30,
            onOutput = { bytes, len ->
                synchronized(output) {
                    output.append(String(bytes, 0, len, StandardCharsets.UTF_8))
                }
            },
            onExit = {
                done.countDown()
            },
        )
        try {
            assertTrue(done.await(10, TimeUnit.SECONDS), "ConPTY child did not exit within 10s")
            val text = synchronized(output) { output.toString() }
            assertTrue(text.contains(marker), "Expected marker '$marker' in output, got: $text")
        } finally {
            pty.close()
        }
    }
}
