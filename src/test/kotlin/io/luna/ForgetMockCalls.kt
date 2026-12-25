package io.luna

import org.junit.jupiter.api.extension.AfterAllCallback
import org.junit.jupiter.api.extension.BeforeAllCallback
import org.junit.jupiter.api.extension.ExtensionContext
import org.mockito.Mockito
import org.mockito.listeners.MockCreationListener
import org.mockito.mock.MockCreationSettings
import java.lang.ref.WeakReference

/**
 * Makes every mock forget the calls made to it after each test class. All classes run in one process, and the mocks that
 * they share, such as the world behind `api.predef` and the deep stubs under it, would otherwise keep each call and its
 * arguments until the end of the run, which fills the heap. Stubs stay as they are.
 *
 * JUnit registers this by itself, see `junit-platform.properties`. A test can verify calls across the methods of its
 * class, but not calls that an earlier class made.
 *
 * @author cbartram
 */
class ForgetMockCalls : BeforeAllCallback, AfterAllCallback {

    override fun beforeAll(context: ExtensionContext) {
        // Listens from before the first class makes a mock.
        Mocks
    }

    override fun afterAll(context: ExtensionContext) {
        // A nested class ends while the class around it still runs.
        if (context.requiredTestClass.enclosingClass == null) Mocks.forgetCalls()
    }

    /** The mocks that are still in use, deep stubs among them. Mockito tells of those made on the thread of the tests. */
    private object Mocks : MockCreationListener {

        private val created = ArrayList<WeakReference<Any>>()

        init {
            Mockito.framework().addListener(this)
        }

        override fun onMockCreated(mock: Any, settings: MockCreationSettings<*>) {
            synchronized(created) { created.add(WeakReference(mock)) }
        }

        fun forgetCalls() {
            val mocks = synchronized(created) {
                created.removeIf { it.get() == null }
                created.mapNotNull { it.get() }
            }
            // Mockito first reports a stubbing that a test has left unfinished, which is not for this to fail on.
            for (mock in mocks) runCatching { Mockito.clearInvocations(mock) }
        }
    }
}
