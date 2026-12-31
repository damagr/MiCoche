@file:UseSerializers(DateSerializer::class, TimeSerializer::class, DateTimeSerializer::class)

package com.micoche

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

enum class Energy(val label: String, val unit: String, val per100: String) {
    FUEL("Combustible", "L", "l/100 km"),
    ELECTRICITY("Electricidad", "kWh", "kWh/100 km"),
}

enum class Fuel(val label: String, val energy: Energy = Energy.FUEL) {
    G95("Gasolina 95"),
    G98("Gasolina 98"),
    DIESEL("Diésel"),
    DIESEL_PREMIUM("Diésel premium"),
    GLP("GLP"),
    ELECTRIC("Electricidad", Energy.ELECTRICITY),
}

/** Lo que mueve al coche; decide qué se le puede echar. No se guarda: sale de [Vehicle.fuel] y [Vehicle.plugIn]. */
enum class Motor(val label: String, val fuels: List<Fuel>) {
    COMBUSTION("Combustión o híbrido sin enchufe", listOf(Fuel.G95, Fuel.G98, Fuel.DIESEL, Fuel.DIESEL_PREMIUM)),
    // Los de gas arrancan con gasolina y llevan los dos depósitos.
    GAS("Gas (GLP)", listOf(Fuel.GLP, Fuel.G95, Fuel.G98)),
    PLUG_IN("Híbrido enchufable", COMBUSTION.fuels + Fuel.ELECTRIC),
    ELECTRIC("Eléctrico", listOf(Fuel.ELECTRIC)),
}

enum class CarColor(val label: String, val hex: String) {
    WHITE("Blanco", "#f2f3f1"),
    SILVER("Plata", "#a9adb0"),
    GREY("Gris", "#5d6266"),
    BLACK("Negro", "#0c0d0f"),
    RED("Rojo", "#a10f16"),
    BLUE("Azul", "#123f8c"),
    GREEN("Verde", "#1f4a33"),
    YELLOW("Amarillo", "#e0a90f"),
    ORANGE("Naranja", "#c9511c"),
    BROWN("Marrón", "#4a3425"),
}

/** Decide qué vehículo se ve en el taller: [file] es su modelo en assets/taller/coches. */
enum class VehicleType(val label: String, val file: String) {
    CITY("Urbano", "urbano"),
    HATCHBACK("Compacto", "compacto"),
    SEDAN("Sedán", "sedan"),
    ESTATE("Familiar", "familiar"),
    COUPE("Coupé", "coupe"),
    SPORT("Deportivo", "deportivo"),
    MINIVAN("Monovolumen", "monovolumen"),
    SUV("SUV", "suv"),
    OFFROAD("Todoterreno", "todoterreno"),
    PICKUP("Pickup", "pickup"),
    MOTORCYCLE("Moto", "moto"),
}

enum class DeadlineType(val label: String) {
    ITV("ITV"),
    INSURANCE("Seguro"),
    TAX("Impuesto de circulación"),
    OTHER("Otro"),
}

/** [guid] identifica el vehículo en Fuelio, para que volver a importar no lo duplique. */
@Entity(indices = [Index("guid", unique = true)])
@Serializable
data class Vehicle(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String = "",
    val make: String = "",
    val model: String = "",
    val year: Int? = null,
    val plate: String = "",
    val tankMl: Int? = null,
    val fuel: Fuel = Fuel.G95,
    /** Híbrido enchufable: gasta [fuel] y también electricidad. */
    @ColumnInfo(defaultValue = "0") val plugIn: Boolean = false,
    val batteryWh: Int? = null,
    @ColumnInfo(defaultValue = "WHITE") val color: CarColor = CarColor.WHITE,
    @ColumnInfo(defaultValue = "HATCHBACK") val type: VehicleType = VehicleType.HATCHBACK,
    /** Los que tenía al empezar a usar la app. */
    val initialKm: Int? = null,
    /** Modelo 3D elegido a mano: id del catálogo o [VehicleType.file]. Null para el que corresponda. */
    val look: String? = null,
    val guid: String? = null,
) {
    val motor get() = when {
        fuel == Fuel.ELECTRIC -> Motor.ELECTRIC
        plugIn -> Motor.PLUG_IN
        fuel == Fuel.GLP -> Motor.GAS
        else -> Motor.COMBUSTION
    }
    val energies get() = motor.fuels.map { it.energy }.distinct()
}

/**
 * Repostaje o recarga. Las cantidades son enteros: mililitros, milésimas de euro por litro y céntimos pagados.
 * Con electricidad, [ml] son Wh y [milliPrice] milésimas de euro por kWh.
 */
@Entity(
    foreignKeys = [ForeignKey(Vehicle::class, ["id"], ["vehicleId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("vehicleId"), Index("guid", unique = true)],
)
@Serializable
data class Refuel(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val date: LocalDate,
    val time: LocalTime? = null,
    val km: Int,
    val ml: Int,
    val milliPrice: Int,
    val cents: Int,
    val full: Boolean = true,
    /** Antes de este hubo algún repostaje que no se apuntó. */
    val missed: Boolean = false,
    val fuel: Fuel,
    val station: String = "",
    val notes: String = "",
    val guid: String? = null,
)

@Entity(
    foreignKeys = [ForeignKey(Vehicle::class, ["id"], ["vehicleId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("vehicleId")],
)
@Serializable
data class Service(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val type: String,
    val date: LocalDate,
    val km: Int,
    val cents: Int = 0,
    val notes: String = "",
    /** Nombres de archivo en [photoFolder]. */
    @ColumnInfo(defaultValue = "[]") val photos: List<String> = emptyList(),
    /** El principal de su factura, si se apuntó junto con otros. */
    val parentId: Long? = null,
)

/**
 * Cada cuánto toca un mantenimiento: por km, por meses o lo que llegue antes.
 * [lastDate] y [lastKm] son de la última vez que se hizo, si no está en el historial.
 */
@Entity(
    foreignKeys = [ForeignKey(Vehicle::class, ["id"], ["vehicleId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("vehicleId", "type", unique = true)],
)
@Serializable
data class ServicePlan(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val type: String,
    val everyKm: Int? = null,
    val everyMonths: Int? = null,
    val lastDate: LocalDate? = null,
    val lastKm: Int? = null,
)

@Entity(
    foreignKeys = [ForeignKey(Vehicle::class, ["id"], ["vehicleId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("vehicleId")],
)
@Serializable
data class Deadline(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val type: DeadlineType,
    val date: LocalDate,
    val warnDays: Int = 30,
    val cents: Int? = null,
    val notes: String = "",
    /** Si se paga en varias veces, por orden de fecha; [cents] es la suma. */
    @ColumnInfo(defaultValue = "[]") val payments: List<Payment> = emptyList(),
)

@Serializable
data class Payment(val date: LocalDate, val cents: Int)

/** Solo se guarda el último sitio de cada vehículo. */
@Entity(foreignKeys = [ForeignKey(Vehicle::class, ["id"], ["vehicleId"], onDelete = ForeignKey.CASCADE)])
@Serializable
data class Parking(
    @PrimaryKey val vehicleId: Long,
    val latitude: Double,
    val longitude: Double,
    val at: LocalDateTime,
    val note: String = "",
)

private val SAME_INVOICE = Regex("En la misma factura que «(.+)»")

/** Hasta la versión 1.7.3, lo de una misma factura solo se sabía por la nota. */
fun linkInvoices(services: List<Service>) = services.map { service ->
    val type = SAME_INVOICE.matchEntire(service.notes)?.groupValues?.get(1)
    val main = if (type == null || service.parentId != null) null else services.find {
        it.id != service.id && it.vehicleId == service.vehicleId && it.type == type && it.date == service.date && it.km == service.km &&
            !SAME_INVOICE.matches(it.notes)
    }
    if (main == null) service else service.copy(parentId = main.id, notes = "")
}

/** Todo lo guardado. Son unos cientos de filas, así que se maneja entero. */
@Serializable
data class Garage(
    val vehicles: List<Vehicle> = emptyList(),
    val refuels: List<Refuel> = emptyList(),
    val services: List<Service> = emptyList(),
    val plans: List<ServicePlan> = emptyList(),
    val deadlines: List<Deadline> = emptyList(),
    val parkings: List<Parking> = emptyList(),
) {
    fun only(vehicle: Vehicle) = Garage(
        listOf(vehicle),
        refuels.filter { it.vehicleId == vehicle.id },
        services.filter { it.vehicleId == vehicle.id },
        plans.filter { it.vehicleId == vehicle.id },
        deadlines.filter { it.vehicleId == vehicle.id },
        parkings.filter { it.vehicleId == vehicle.id },
    )

    /** Último cuentakilómetros conocido. */
    val km get() = (
        refuels.map { it.km } + services.map { it.km } + plans.mapNotNull { it.lastKm } + vehicles.mapNotNull { it.initialKm }
    ).maxOrNull()
}

class Converters {
    @TypeConverter fun names(value: List<String>) = Json.encodeToString(value)
    @TypeConverter fun names(value: String): List<String> = Json.decodeFromString(value)
    @TypeConverter fun payments(value: List<Payment>) = Json.encodeToString(value)
    @TypeConverter fun payments(value: String): List<Payment> = Json.decodeFromString(value)
    @TypeConverter fun date(value: LocalDate?) = value?.toString()
    @TypeConverter fun date(value: String?): LocalDate? = value?.let(LocalDate::parse)
    @TypeConverter fun time(value: LocalTime?) = value?.toString()
    @TypeConverter fun time(value: String?): LocalTime? = value?.let(LocalTime::parse)
    @TypeConverter fun dateTime(value: LocalDateTime?) = value?.toString()
    @TypeConverter fun dateTime(value: String?): LocalDateTime? = value?.let(LocalDateTime::parse)
}

@Dao
abstract class CarDao {
    @Query("SELECT * FROM Vehicle ORDER BY name COLLATE LOCALIZED") abstract fun vehicles(): Flow<List<Vehicle>>
    @Query("SELECT * FROM Refuel ORDER BY date, km") abstract fun refuels(): Flow<List<Refuel>>
    @Query("SELECT * FROM Service ORDER BY date, km") abstract fun services(): Flow<List<Service>>
    @Query("SELECT * FROM ServicePlan ORDER BY type") abstract fun plans(): Flow<List<ServicePlan>>
    @Query("SELECT * FROM Deadline ORDER BY date") abstract fun deadlines(): Flow<List<Deadline>>
    @Query("SELECT * FROM Parking") abstract fun parkings(): Flow<List<Parking>>

    fun garage(): Flow<Garage> = combine(
        combine(vehicles(), refuels(), services(), ::Triple),
        combine(plans(), deadlines(), parkings(), ::Triple),
    ) { (vehicles, refuels, services), (plans, deadlines, parkings) ->
        Garage(vehicles, refuels, services, plans, deadlines, parkings)
    }

    @Upsert abstract suspend fun save(vehicle: Vehicle): Long
    @Upsert abstract suspend fun save(refuel: Refuel)
    @Upsert abstract suspend fun save(services: List<Service>): List<Long>
    /** Guarda [main] y, anidado en él, lo demás de su factura. Devuelve su id. */
    @Transaction
    open suspend fun save(main: Service, nested: List<Service>): Long {
        val id = save(listOf(main)).first().takeIf { main.id == 0L } ?: main.id
        save(nested.map { it.copy(parentId = id) })
        return id
    }

    @Upsert abstract suspend fun save(plan: ServicePlan)
    @Upsert abstract suspend fun save(deadline: Deadline)
    @Upsert abstract suspend fun save(parking: Parking)

    @Delete abstract suspend fun delete(vehicle: Vehicle)
    @Delete abstract suspend fun delete(refuel: Refuel)
    @Delete abstract suspend fun delete(services: List<Service>)
    @Delete abstract suspend fun delete(plan: ServicePlan)
    @Delete abstract suspend fun delete(deadline: Deadline)
    @Delete abstract suspend fun delete(parking: Parking)

    @Transaction
    open suspend fun renew(done: List<Service>, next: Deadline) {
        save(done)
        save(next)
    }

    @Query("SELECT id FROM Vehicle WHERE guid = :guid") protected abstract suspend fun findVehicle(guid: String): Long?
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun addNew(refuels: List<Refuel>): List<Long>

    /** Añade lo que falte, sin tocar lo ya importado. Devuelve el vehículo y cuántos repostajes eran nuevos. */
    @Transaction
    open suspend fun addExport(vehicle: Vehicle, refuels: List<Refuel>): Pair<Long, Int> {
        val id = vehicle.guid?.let { findVehicle(it) } ?: save(vehicle)
        return id to addNew(refuels.map { it.copy(vehicleId = id) }).count { it != -1L }
    }

    @Query("DELETE FROM Vehicle") protected abstract suspend fun clear()
    @Insert protected abstract suspend fun addVehicles(list: List<Vehicle>)
    @Insert protected abstract suspend fun addRefuels(list: List<Refuel>)
    @Insert protected abstract suspend fun addServices(list: List<Service>)
    @Insert protected abstract suspend fun addPlans(list: List<ServicePlan>)
    @Insert protected abstract suspend fun addDeadlines(list: List<Deadline>)
    @Insert protected abstract suspend fun addParkings(list: List<Parking>)

    /** Sustituye todo. Si algo falla, no cambia nada. */
    @Transaction
    open suspend fun restore(garage: Garage) {
        clear() // borra en cascada lo demás
        addVehicles(garage.vehicles)
        addRefuels(garage.refuels)
        addServices(garage.services)
        addPlans(garage.plans)
        addDeadlines(garage.deadlines)
        addParkings(garage.parkings)
    }
}

private val ADD_COLOR = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Vehicle ADD COLUMN color TEXT NOT NULL DEFAULT 'WHITE'")
    }
}

private val ADD_TYPE = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Vehicle ADD COLUMN type TEXT NOT NULL DEFAULT 'HATCHBACK'")
    }
}

private val ADD_START_AND_PAYMENTS = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Vehicle ADD COLUMN initialKm INTEGER")
        db.execSQL("ALTER TABLE ServicePlan ADD COLUMN lastDate TEXT")
        db.execSQL("ALTER TABLE ServicePlan ADD COLUMN lastKm INTEGER")
        db.execSQL("ALTER TABLE Deadline ADD COLUMN payments TEXT NOT NULL DEFAULT '[]'")
    }
}

private val ADD_LOOK = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Vehicle ADD COLUMN look TEXT")
    }
}

private val ADD_PHOTOS = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Service ADD COLUMN photos TEXT NOT NULL DEFAULT '[]'")
    }
}

private val ADD_PARENT = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Service ADD COLUMN parentId INTEGER")
    }
}

private val ADD_PLUG_IN = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE Vehicle ADD COLUMN plugIn INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE Vehicle ADD COLUMN batteryWh INTEGER")
    }
}

@Database(
    entities = [Vehicle::class, Refuel::class, Service::class, ServicePlan::class, Deadline::class, Parking::class],
    version = 8,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class CarDatabase : RoomDatabase() {
    abstract fun dao(): CarDao

    companion object {
        @Volatile private var instance: CarDatabase? = null

        /** Una sola instancia: la comparten la pantalla y los avisos en segundo plano. */
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, CarDatabase::class.java, "micoche.db")
                .addMigrations(ADD_COLOR, ADD_TYPE, ADD_START_AND_PAYMENTS, ADD_PHOTOS, ADD_LOOK, ADD_PARENT, ADD_PLUG_IN).build().also { instance = it }
        }
    }
}
