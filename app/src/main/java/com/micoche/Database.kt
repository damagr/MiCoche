package com.micoche

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

enum class Fuel(val label: String) {
    G95("Gasolina 95"),
    G98("Gasolina 98"),
    DIESEL("Diésel"),
    DIESEL_PREMIUM("Diésel premium"),
    GLP("GLP"),
}

enum class DeadlineType(val label: String) {
    ITV("ITV"),
    INSURANCE("Seguro"),
    TAX("Impuesto de circulación"),
    OTHER("Otro"),
}

/** [guid] identifica el vehículo en Fuelio, para que volver a importar no lo duplique. */
@Entity(indices = [Index("guid", unique = true)])
data class Vehicle(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String = "",
    val make: String = "",
    val model: String = "",
    val year: Int? = null,
    val plate: String = "",
    val tankMl: Int? = null,
    val fuel: Fuel = Fuel.G95,
    val guid: String? = null,
)

/** Las cantidades son enteros: mililitros, milésimas de euro por litro y céntimos pagados. */
@Entity(
    foreignKeys = [ForeignKey(Vehicle::class, ["id"], ["vehicleId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("vehicleId"), Index("guid", unique = true)],
)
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
data class Service(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val type: String,
    val date: LocalDate,
    val km: Int,
    val cents: Int = 0,
    val notes: String = "",
)

/** Cada cuánto toca un mantenimiento: por km, por meses o lo que llegue antes. */
@Entity(
    foreignKeys = [ForeignKey(Vehicle::class, ["id"], ["vehicleId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("vehicleId", "type", unique = true)],
)
data class ServicePlan(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val type: String,
    val everyKm: Int? = null,
    val everyMonths: Int? = null,
)

@Entity(
    foreignKeys = [ForeignKey(Vehicle::class, ["id"], ["vehicleId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("vehicleId")],
)
data class Deadline(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val vehicleId: Long,
    val type: DeadlineType,
    val date: LocalDate,
    val warnDays: Int = 30,
    val cents: Int? = null,
    val notes: String = "",
)

/** Solo se guarda el último sitio de cada vehículo. */
@Entity(foreignKeys = [ForeignKey(Vehicle::class, ["id"], ["vehicleId"], onDelete = ForeignKey.CASCADE)])
data class Parking(
    @PrimaryKey val vehicleId: Long,
    val latitude: Double,
    val longitude: Double,
    val at: LocalDateTime,
    val note: String = "",
)

/** Todo lo guardado. Son unos cientos de filas, así que se maneja entero. */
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
    val km get() = (refuels.map { it.km } + services.map { it.km }).maxOrNull()
}

class Converters {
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
    @Upsert abstract suspend fun save(service: Service)
    @Upsert abstract suspend fun save(plan: ServicePlan)
    @Upsert abstract suspend fun save(deadline: Deadline)
    @Upsert abstract suspend fun save(parking: Parking)

    @Delete abstract suspend fun delete(vehicle: Vehicle)
    @Delete abstract suspend fun delete(refuel: Refuel)
    @Delete abstract suspend fun delete(service: Service)
    @Delete abstract suspend fun delete(plan: ServicePlan)
    @Delete abstract suspend fun delete(deadline: Deadline)
    @Delete abstract suspend fun delete(parking: Parking)
}

@Database(
    entities = [Vehicle::class, Refuel::class, Service::class, ServicePlan::class, Deadline::class, Parking::class],
    version = 1,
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
                .build().also { instance = it }
        }
    }
}
