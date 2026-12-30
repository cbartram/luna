package game.content.zombiePirateLocker

import api.predef.*
import game.obj.crossings.ImportedObjects

val lockerId = ImportedObjects.number(ZombiePirateLocker.LOCKER)

object1(lockerId) { ZombiePirateLocker.open(plr, gameObject) }
useItem(ZombiePirateLocker.KEY).onObject(lockerId) { ZombiePirateLocker.open(plr, gameObject) }
