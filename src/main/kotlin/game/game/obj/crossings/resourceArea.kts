package game.obj.crossings

import api.predef.*
import io.luna.game.event.impl.LoginEvent

object1(ResourceAreaGate.id, { _, _ -> ResourceAreaGate.POLICY }) { ResourceAreaGate.open(plr, gameObject) }
object2(ResourceAreaGate.id, { _, _ -> ResourceAreaGate.POLICY }) { ResourceAreaGate.peek(plr) }

on(LoginEvent::class) { ResourceAreaGate.login(plr) }
