package net.osmand.aidlapi.map

import android.os.Bundle
import android.os.Parcel
import android.os.Parcelable

/** Part of the OsmAnd reply (getAppInfo). Name and package must match OsmAnd, or Android cannot unpack the reply. */
class ALatLon private constructor(p: Parcel) : Parcelable {
    val latitude: Double
    val longitude: Double

    init {
        val b = p.readBundle(ALatLon::class.java.classLoader)
        latitude = b?.getDouble("latitude") ?: 0.0
        longitude = b?.getDouble("longitude") ?: 0.0
    }

    override fun describeContents() = 0
    override fun writeToParcel(p: Parcel, flags: Int) = p.writeBundle(Bundle().also { it.putDouble("latitude", latitude); it.putDouble("longitude", longitude) })

    companion object {
        @JvmField val CREATOR = object : Parcelable.Creator<ALatLon> {
            override fun createFromParcel(p: Parcel) = ALatLon(p)
            override fun newArray(n: Int) = arrayOfNulls<ALatLon>(n)
        }
    }
}
