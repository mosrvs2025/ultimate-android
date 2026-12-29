package app.ultimate.sshclient

import app.ultimate.terminal.FarRuns
import app.ultimate.terminal.Ran
import app.ultimate.terminal.SavedMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

/**
 * A saved command on a saved host, with nobody there to answer questions: only a server you already trusted, and only with a key or a
 * password you kept. Anything else says what to do first.
 */
class FarCommands(private val vault: VaultStore) : FarRuns {
    override fun hosts() = vault.hosts.value.map { it.id to it.name }
    override suspend fun run(host: String, command: String, seconds: Long): Ran = runInterruptible(Dispatchers.IO) {
        val started = System.nanoTime(); fun took() = ((System.nanoTime() - started) / 1_000_000_000).toInt()
        val h = vault.hosts.value.firstOrNull { it.id == host } ?: return@runInterruptible Ran("That host isn't here any more.", 1, 0)
        val password = if (h.auth == Auth.Password) vault.password(h.id) else null
        val keys = when (h.auth) { Auth.Key -> listOfNotNull(vault.keyPair(h.identityId)); Auth.Password -> emptyList(); Auth.Ask -> vault.identities.value.mapNotNull { vault.keyPair(it.id) } }
        if (password == null && keys.isEmpty()) return@runInterruptible Ran("${h.name} asks for a password each time. Save a key or the password for it in SSH hosts first.", 1, 0)
        var stranger = false
        val shell = RemoteShell(h.address, h.port, h.user, password, keys, { fp, _ -> (KnownHosts.check(vault.knownFingerprints(), h.address, h.port, fp) == KnownHosts.Verdict.Match).also { stranger = !it } }, { _, _ -> }, { })
        try {
            shell.connect(80, 24); val (text, code) = shell.exec(command, seconds); vault.touch(h.id); Ran(SavedMath.plain(text), code, took())
        } catch (e: RemoteException) { Ran(if (stranger) "I don't know this server's key yet, or it changed. Connect to ${h.name} once yourself and look at it." else e.message ?: "It didn't connect.", 1, took())
        } catch (e: java.io.IOException) { Ran("The connection to ${h.name} dropped.", 1, took())
        } finally { shell.close() }
    }
}
