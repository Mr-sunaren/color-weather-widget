package com.example.weatherreport

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

class WeatherWorker(
    private val context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        fun schedulePeriodic(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<WeatherWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                "color_weather_periodic",
                ExistingPeriodicWorkPolicy.KEEP,
                req
            )
        }

        fun runNow(ctx: Context) {
            val req = OneTimeWorkRequestBuilder<WeatherWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueue(req)
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val lat = AppSettings.getLat(context)
            val lon = AppSettings.getLon(context)
            val url = URL(
                "https://api.open-meteo.com/v1/forecast" +
                        "?latitude=$lat&longitude=$lon" +
                        "&current=weather_code" +
                        "&hourly=weather_code" +
                        "&daily=wind_speed_10m_max" +
                        "&forecast_days=7&timezone=auto"
            )
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 10000
            }
            val json = JSONObject(conn.inputStream.bufferedReader().readText())
            conn.disconnect()

            val currentCode = json.getJSONObject("current").getInt("weather_code")
            val currentType = WeatherEvaluator.fromWmoCode(currentCode)

            val hourlyCodes = json.getJSONObject("hourly").getJSONArray("weather_code")
            val dailyWinds = json.getJSONObject("daily").getJSONArray("wind_speed_10m_max")

            val dailyTypes = mutableListOf<WeatherType>()
            val dailyAmTypes = mutableListOf<WeatherType>()
            val dailyPmTypes = mutableListOf<WeatherType>()

            for (day in 0 until 7) {
                val wind = dailyWinds.optDouble(day, 0.0)
                val start = day * 24
                val mid = minOf(start + 12, hourlyCodes.length())
                val end = minOf(start + 24, hourlyCodes.length())

                val amList = (start until mid).map { h ->
                    WeatherEvaluator.fromWmoCode(hourlyCodes.getInt(h), wind)
                }
                val pmList = (mid until end).map { h ->
                    WeatherEvaluator.fromWmoCode(hourlyCodes.getInt(h), wind)
                }
                val amDom = WeatherEvaluator.pickDominant(amList)
                val pmDom = WeatherEvaluator.pickDominant(pmList)

                dailyAmTypes.add(amDom)
                dailyPmTypes.add(pmDom)
                dailyTypes.add(WeatherEvaluator.pickDominant(amList + pmList))
            }

            AppSettings.saveCachedWeather(context, currentType, dailyTypes, dailyAmTypes, dailyPmTypes)
            Widget1Provider.updateAll(context)
            Widget2Provider.updateAll(context)
            Widget3Provider.updateAll(context)
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            WeatherWorker.schedulePeriodic(context)
            WeatherWorker.runNow(context)
        }
    }
}