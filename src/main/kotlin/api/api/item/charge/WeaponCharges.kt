package api.item.charge

import com.google.gson.annotations.SerializedName

/**
 * What is inside one charged weapon, stored on its [io.luna.game.model.item.DynamicItem].
 *
 * The full name of this class is written into player saves as `weapon_charges@api.item.charge.WeaponCharges`. If it is
 * renamed or moved, or if a serialized field name changes, saved contents are dropped when they load and players lose
 * the items inside their weapons.
 *
 * @property emptyId The id of the empty weapon, so the weapon can be emptied when its definition is gone.
 * @property ids The ids of the items inside.
 * @property amounts The amount of each item, in the order of [ids]. An amount can be 0.
 * @author cbartram
 */
class WeaponCharges(
    @field:SerializedName("empty_id") val emptyId: Int = -1,
    @field:SerializedName("ids") val ids: IntArray = IntArray(0),
    @field:SerializedName("amounts") val amounts: IntArray = IntArray(0)
)
