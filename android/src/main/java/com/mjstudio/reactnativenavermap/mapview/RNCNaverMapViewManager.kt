package com.mjstudio.reactnativenavermap.mapview

import android.graphics.PointF
import android.view.Gravity
import android.view.View
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReadableMap
import com.facebook.react.uimanager.LayoutShadowNode
import com.facebook.react.uimanager.PixelUtil
import com.facebook.react.uimanager.ReactStylesDiffMap
import com.facebook.react.uimanager.StateWrapper
import com.facebook.react.uimanager.ThemedReactContext
import com.facebook.react.uimanager.annotations.ReactProp
import com.mjstudio.reactnativenavermap.RNCNaverMapViewManagerSpec
import com.mjstudio.reactnativenavermap.event.NaverMapCameraChangeEvent
import com.mjstudio.reactnativenavermap.event.NaverMapCameraIdleEvent
import com.mjstudio.reactnativenavermap.event.NaverMapClusterLeafTapEvent
import com.mjstudio.reactnativenavermap.event.NaverMapClusterTapEvent
import com.mjstudio.reactnativenavermap.event.NaverMapCoordinateToScreenEvent
import com.mjstudio.reactnativenavermap.event.NaverMapCustomStyleLoadFailedEvent
import com.mjstudio.reactnativenavermap.event.NaverMapCustomStyleLoadedEvent
import com.mjstudio.reactnativenavermap.event.NaverMapInitializeEvent
import com.mjstudio.reactnativenavermap.event.NaverMapLoadedEvent
import com.mjstudio.reactnativenavermap.event.NaverMapLongTapEvent
import com.mjstudio.reactnativenavermap.event.NaverMapOptionChangeEvent
import com.mjstudio.reactnativenavermap.event.NaverMapRenderedEvent
import com.mjstudio.reactnativenavermap.event.NaverMapScreenToCoordinateEvent
import com.mjstudio.reactnativenavermap.event.NaverMapSnapshotFailedEvent
import com.mjstudio.reactnativenavermap.event.NaverMapSnapshotReadyEvent
import com.mjstudio.reactnativenavermap.event.NaverMapSymbolTapEvent
import com.mjstudio.reactnativenavermap.event.NaverMapTapEvent
import com.mjstudio.reactnativenavermap.module.RNCNaverMapInfoWindowRegistry
import com.mjstudio.reactnativenavermap.overlay.marker.cluster.RNCNaverMapClusterCaption
import com.mjstudio.reactnativenavermap.overlay.marker.cluster.RNCNaverMapClusterDataHolder
import com.mjstudio.reactnativenavermap.overlay.marker.cluster.RNCNaverMapClusterKey
import com.mjstudio.reactnativenavermap.overlay.marker.cluster.RNCNaverMapClusterMarkerUpdater
import com.mjstudio.reactnativenavermap.overlay.marker.cluster.RNCNaverMapClusterTag
import com.mjstudio.reactnativenavermap.overlay.marker.cluster.RNCNaverMapClusterTagMergeStrategy
import com.mjstudio.reactnativenavermap.overlay.marker.cluster.RNCNaverMapLeafDataHolder
import com.mjstudio.reactnativenavermap.overlay.marker.cluster.RNCNaverMapLeafMarkerHolder
import com.mjstudio.reactnativenavermap.overlay.marker.cluster.RNCNaverMapLeafMarkerUpdater
import com.mjstudio.reactnativenavermap.util.CameraAnimationUtil
import com.mjstudio.reactnativenavermap.util.RectUtil
import com.mjstudio.reactnativenavermap.util.dp
import com.mjstudio.reactnativenavermap.util.emitEvent
import com.mjstudio.reactnativenavermap.util.getDoubleOrNull
import com.mjstudio.reactnativenavermap.util.getIntOrNull
import com.mjstudio.reactnativenavermap.util.getLatLng
import com.mjstudio.reactnativenavermap.util.getLatLngBoundsOrNull
import com.mjstudio.reactnativenavermap.util.isValidNumber
import com.mjstudio.reactnativenavermap.util.px
import com.mjstudio.reactnativenavermap.util.registerDirectEvent
import com.mjstudio.reactnativenavermap.util.view.SizeReportingShadowNode
import com.naver.maps.geometry.LatLng
import com.naver.maps.geometry.LatLngBounds
import com.naver.maps.map.CameraPosition
import com.naver.maps.map.CameraUpdate
import com.naver.maps.map.LocationTrackingMode
import com.naver.maps.map.NaverMap
import com.naver.maps.map.NaverMap.LAYER_GROUP_BICYCLE
import com.naver.maps.map.NaverMap.LAYER_GROUP_BUILDING
import com.naver.maps.map.NaverMap.LAYER_GROUP_CADASTRAL
import com.naver.maps.map.NaverMap.LAYER_GROUP_MOUNTAIN
import com.naver.maps.map.NaverMap.LAYER_GROUP_TRAFFIC
import com.naver.maps.map.NaverMap.LAYER_GROUP_TRANSIT
import com.naver.maps.map.NaverMap.MapType.Basic
import com.naver.maps.map.NaverMap.MapType.Hybrid
import com.naver.maps.map.NaverMap.MapType.Navi
import com.naver.maps.map.NaverMap.MapType.NaviHybrid
import com.naver.maps.map.NaverMap.MapType.None
import com.naver.maps.map.NaverMap.MapType.Satellite
import com.naver.maps.map.NaverMap.MapType.Terrain
import com.naver.maps.map.NaverMapOptions
import com.naver.maps.map.clustering.Clusterer
import com.naver.maps.map.clustering.DefaultThresholdStrategy
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

class RNCNaverMapViewManager(
  private val infoWindowRegistry: RNCNaverMapInfoWindowRegistry,
) : RNCNaverMapViewManagerSpec<RNCNaverMapViewWrapper>() {
  override fun getName(): String = NAME

  private var initialMapOptions: NaverMapOptions? = null
  private var animationDuration = 0
  private var animationEasing = CameraAnimationUtil.numberToCameraAnimationEasing(0)
  private var isFirstCameraMoving = true
  private var lastClustersPropKey = "NOT_SET"

  private val clustererHolders = mutableMapOf<String, RNCNaverMapLeafDataHolder>()

  private lateinit var reactAppContext: ReactApplicationContext

  override fun createViewInstance(
    reactTag: Int,
    reactContext: ThemedReactContext,
    initialProps: ReactStylesDiffMap?,
    stateWrapper: StateWrapper?,
  ): RNCNaverMapViewWrapper {
    reactAppContext = reactContext.reactApplicationContext
    initialMapOptions =
      NaverMapOptions().apply {
        if (initialProps?.hasKey("isUseTextureViewAndroid") == true) {
          useTextureView(initialProps.getBoolean("isUseTextureViewAndroid", false))
        }
        initialProps?.getString("locale")?.also { locale ->
          locale(Locale.forLanguageTag(locale))
        }
        initialProps?.getInt("fpsLimit", -1)?.also { fps ->
          if (fps > 0) {
            fpsLimit(fps)
          }
        }
        // Covers the frames drawn before the map is ready and the props are applied.
        if (initialProps?.getBoolean("isNightModeEnabled", false) == true && initialProps.getString("mapType") == "Navi") {
          backgroundColor(NaverMap.DEFAULT_BACKGROUND_COLOR_DARK)
          backgroundResource(NaverMap.DEFAULT_BACKGROUND_DRWABLE_DARK)
        }
      }
    return super.createViewInstance(reactTag, reactContext, initialProps, stateWrapper)
  }

  override fun createViewInstance(reactContext: ThemedReactContext): RNCNaverMapViewWrapper =
    RNCNaverMapViewWrapper(reactContext, initialMapOptions ?: NaverMapOptions())

  override fun onDropViewInstance(view: RNCNaverMapViewWrapper) {
    view.mapView?.withExistingMap { infoWindowRegistry.closeForMap(it) }
    view.doDestroy()
    clustererHolders.forEach { (_, u) -> u.onDetach() }
    clustererHolders.clear()
    lastClustersPropKey = "NOT_SET"
    isFirstCameraMoving = true
    super.onDropViewInstance(view)
  }

  override fun getExportedCustomDirectEventTypeConstants(): MutableMap<String, Any> =
    (super.getExportedCustomDirectEventTypeConstants() ?: mutableMapOf()).apply {
      registerDirectEvent(this, NaverMapInitializeEvent.EVENT_NAME)
      registerDirectEvent(this, NaverMapLoadedEvent.EVENT_NAME)
      registerDirectEvent(this, NaverMapRenderedEvent.EVENT_NAME)
      registerDirectEvent(this, NaverMapOptionChangeEvent.EVENT_NAME)
      registerDirectEvent(this, NaverMapCameraChangeEvent.EVENT_NAME)
      registerDirectEvent(this, NaverMapCameraIdleEvent.EVENT_NAME)
      registerDirectEvent(this, NaverMapTapEvent.EVENT_NAME)
      registerDirectEvent(this, NaverMapLongTapEvent.EVENT_NAME)
      registerDirectEvent(this, NaverMapSymbolTapEvent.EVENT_NAME)
      registerDirectEvent(this, NaverMapScreenToCoordinateEvent.EVENT_NAME)
      registerDirectEvent(this, NaverMapCoordinateToScreenEvent.EVENT_NAME)
      registerDirectEvent(this, NaverMapClusterTapEvent.EVENT_NAME)
      registerDirectEvent(this, NaverMapClusterLeafTapEvent.EVENT_NAME)
      registerDirectEvent(this, NaverMapCustomStyleLoadedEvent.EVENT_NAME)
      registerDirectEvent(this, NaverMapCustomStyleLoadFailedEvent.EVENT_NAME)
      registerDirectEvent(this, NaverMapSnapshotReadyEvent.EVENT_NAME)
      registerDirectEvent(this, NaverMapSnapshotFailedEvent.EVENT_NAME)
    }

  private fun RNCNaverMapViewWrapper?.withMapView(callback: (mapView: RNCNaverMapView) -> Unit) {
    this?.mapView?.run(callback)
  }

  private fun RNCNaverMapViewWrapper?.withMap(callback: (map: NaverMap) -> Unit) {
    this?.mapView?.withMap(callback)
  }

  override fun needsCustomLayoutForChildren(): Boolean = true

  override fun addView(
    parent: RNCNaverMapViewWrapper,
    child: View,
    index: Int,
  ) {
    parent.withMapView {
      it.addOverlay(child, index)
    }
  }

  override fun getChildCount(parent: RNCNaverMapViewWrapper): Int = parent.mapView?.overlays?.size ?: 0

  override fun getChildAt(
    parent: RNCNaverMapViewWrapper,
    index: Int,
  ): View? = parent.mapView?.overlays?.get(index)

  override fun removeViewAt(
    parent: RNCNaverMapViewWrapper,
    index: Int,
  ) {
    parent.withMapView {
      it.removeOverlay(index)
    }
  }

  override fun createShadowNodeInstance(): LayoutShadowNode {
    // A custom shadow node is needed in order to pass back the width/height of the map to the
    // view manager so that it can start applying camera moves with bounds.
    return SizeReportingShadowNode()
  }

  // region PROPS

  @ReactProp(name = "isSymbolTapEnabled", defaultBoolean = false)
  override fun setIsSymbolTapEnabled(
    view: RNCNaverMapViewWrapper?,
    value: Boolean,
  ) = view.withMapView {
    it.isSymbolTapEnabled = value
  }

  @ReactProp(name = "isMapRenderedEnabled", defaultBoolean = false)
  override fun setIsMapRenderedEnabled(
    view: RNCNaverMapViewWrapper?,
    value: Boolean,
  ) = view.withMapView {
    it.isMapRenderedEnabled = value
  }

  @ReactProp(name = "mapType")
  override fun setMapType(
    view: RNCNaverMapViewWrapper?,
    value: String?,
  ) {
    view.withMap {
      it.mapType =
        when (value) {
          "Basic" -> Basic
          "Navi" -> Navi
          "Satellite" -> Satellite
          "Hybrid" -> Hybrid
          "Terrain" -> Terrain
          "NaviHybrid" -> NaviHybrid
          "None" -> None
          else -> Basic
        }
      it.updateBackground()
    }
  }

  @ReactProp(name = "layerGroups")
  override fun setLayerGroups(
    view: RNCNaverMapViewWrapper?,
    value: Int,
  ) = view.withMap {
    val building = value and (1 shl 0) != 0
    val traffic = value and (1 shl 1) != 0
    val transit = value and (1 shl 2) != 0
    val bicycle = value and (1 shl 3) != 0
    val mountain = value and (1 shl 4) != 0
    val cadastral = value and (1 shl 5) != 0

    if (it.isLayerGroupEnabled(LAYER_GROUP_BUILDING) != building) {
      it.setLayerGroupEnabled(LAYER_GROUP_BUILDING, building)
    }

    if (it.isLayerGroupEnabled(LAYER_GROUP_TRAFFIC) != traffic) {
      it.setLayerGroupEnabled(LAYER_GROUP_TRAFFIC, traffic)
    }

    if (it.isLayerGroupEnabled(LAYER_GROUP_TRANSIT) != transit) {
      it.setLayerGroupEnabled(LAYER_GROUP_TRANSIT, transit)
    }

    if (it.isLayerGroupEnabled(LAYER_GROUP_BICYCLE) != bicycle) {
      it.setLayerGroupEnabled(LAYER_GROUP_BICYCLE, bicycle)
    }
    if (it.isLayerGroupEnabled(LAYER_GROUP_MOUNTAIN) != mountain) {
      it.setLayerGroupEnabled(LAYER_GROUP_MOUNTAIN, mountain)
    }

    if (it.isLayerGroupEnabled(LAYER_GROUP_CADASTRAL) != cadastral) {
      it.setLayerGroupEnabled(LAYER_GROUP_CADASTRAL, cadastral)
    }
  }

  @ReactProp(name = "initialCamera")
  override fun setInitialCamera(
    view: RNCNaverMapViewWrapper?,
    value: ReadableMap?,
  ) = view.withMapView {
    if (!it.isInitialCameraOrRegionSet) {
      if (isValidNumber(value?.getDoubleOrNull("latitude"))) {
        it.isInitialCameraOrRegionSet = true
        setCamera(view, value)
      }
    }
  }

  @ReactProp(name = "camera")
  override fun setCamera(
    view: RNCNaverMapViewWrapper?,
    value: ReadableMap?,
  ) = view.withMap {
    value?.getLatLng()?.also { latlng ->
      val zoom = value.getDoubleOrNull("zoom") ?: it.cameraPosition.zoom
      val tilt = value.getDoubleOrNull("tilt") ?: it.cameraPosition.tilt
      val bearing = value.getDoubleOrNull("bearing") ?: it.cameraPosition.bearing

      it.moveCamera(
        CameraUpdate
          .toCameraPosition(
            CameraPosition(
              latlng,
              zoom,
              tilt,
              bearing,
            ),
          ).apply {
            if (animationDuration > 0 && !isFirstCameraMoving) {
              animate(animationEasing, animationDuration.toLong())
            }
          },
      )
      isFirstCameraMoving = false
    }
  }

  @ReactProp(name = "initialRegion")
  override fun setInitialRegion(
    view: RNCNaverMapViewWrapper?,
    value: ReadableMap?,
  ) {
    if (isValidNumber(value?.getDoubleOrNull("latitude"))) {
      view.withMapView {
        if (!it.isInitialCameraOrRegionSet) {
          it.isInitialCameraOrRegionSet = true
          setRegion(view, value)
        }
      }
    }
  }

  @ReactProp(name = "region")
  override fun setRegion(
    view: RNCNaverMapViewWrapper?,
    value: ReadableMap?,
  ) = view.withMap {
    value.getLatLngBoundsOrNull()?.run {
      val update =
        CameraUpdate.fitBounds(this).apply {
          if (animationDuration > 0 && !isFirstCameraMoving) {
            animate(animationEasing, animationDuration.toLong())
          }
        }
      it.moveCamera(update)
      isFirstCameraMoving = false
    }
  }

  @ReactProp(name = "animationDuration")
  override fun setAnimationDuration(
    view: RNCNaverMapViewWrapper?,
    value: Int,
  ) {
    animationDuration = value
  }

  @ReactProp(name = "animationEasing")
  override fun setAnimationEasing(
    view: RNCNaverMapViewWrapper?,
    value: Int,
  ) {
    animationEasing = CameraAnimationUtil.numberToCameraAnimationEasing(value)
  }

  @ReactProp(name = "isIndoorEnabled")
  override fun setIsIndoorEnabled(
    view: RNCNaverMapViewWrapper?,
    value: Boolean,
  ) = view.withMap {
    it.isIndoorEnabled = value
  }

  @ReactProp(name = "isNightModeEnabled")
  override fun setIsNightModeEnabled(
    view: RNCNaverMapViewWrapper?,
    value: Boolean,
  ) = view.withMap {
    it.isNightModeEnabled = value
    it.updateBackground()
  }

  // The SDK keeps the light background in night mode, which only the Navi type supports.
  private fun NaverMap.updateBackground() {
    val isNight = isNightModeEnabled && mapType == Navi
    backgroundColor = if (isNight) NaverMap.DEFAULT_BACKGROUND_COLOR_DARK else NaverMap.DEFAULT_BACKGROUND_COLOR_LIGHT
    setBackgroundResource(
      if (isNight) NaverMap.DEFAULT_BACKGROUND_DRWABLE_DARK else NaverMap.DEFAULT_BACKGROUND_DRWABLE_LIGHT,
    )
  }

  @ReactProp(name = "isLiteModeEnabled")
  override fun setIsLiteModeEnabled(
    view: RNCNaverMapViewWrapper?,
    value: Boolean,
  ) = view.withMap {
    it.isLiteModeEnabled = value
  }

  @ReactProp(name = "lightness")
  override fun setLightness(
    view: RNCNaverMapViewWrapper?,
    value: Double,
  ) = view.withMap {
    it.lightness = value.toFloat()
  }

  @ReactProp(name = "buildingHeight")
  override fun setBuildingHeight(
    view: RNCNaverMapViewWrapper?,
    value: Double,
  ) = view.withMap {
    it.buildingHeight = value.toFloat()
  }

  @ReactProp(name = "symbolScale")
  override fun setSymbolScale(
    view: RNCNaverMapViewWrapper?,
    value: Double,
  ) = view.withMap {
    it.symbolScale = value.toFloat()
  }

  @ReactProp(name = "symbolPerspectiveRatio")
  override fun setSymbolPerspectiveRatio(
    view: RNCNaverMapViewWrapper?,
    value: Double,
  ) = view.withMap {
    it.symbolPerspectiveRatio = value.toFloat()
  }

  @ReactProp(name = "mapPadding")
  override fun setMapPadding(
    view: RNCNaverMapViewWrapper?,
    value: ReadableMap?,
  ) = view.withMapView {
    RectUtil.getRect(value, it.resources.displayMetrics.density, defaultValue = 0.0)?.run {
      it.withMap { map ->
        map.setContentPadding(left, top, right, bottom)
      }
    }
  }

  @ReactProp(name = "minZoom")
  override fun setMinZoom(
    view: RNCNaverMapViewWrapper?,
    value: Double,
  ) = view.withMap {
    it.minZoom = value
  }

  @ReactProp(name = "maxZoom")
  override fun setMaxZoom(
    view: RNCNaverMapViewWrapper?,
    value: Double,
  ) = view.withMap {
    it.maxZoom = value
  }

  @ReactProp(name = "isShowCompass")
  override fun setIsShowCompass(
    view: RNCNaverMapViewWrapper?,
    value: Boolean,
  ) = view.withMap {
    it.uiSettings.isCompassEnabled = value
  }

  @ReactProp(name = "isShowScaleBar")
  override fun setIsShowScaleBar(
    view: RNCNaverMapViewWrapper?,
    value: Boolean,
  ) = view.withMap {
    it.uiSettings.isScaleBarEnabled = value
  }

  @ReactProp(name = "isShowZoomControls")
  override fun setIsShowZoomControls(
    view: RNCNaverMapViewWrapper?,
    value: Boolean,
  ) = view.withMap {
    it.uiSettings.isZoomControlEnabled = value
  }

  @ReactProp(name = "isShowIndoorLevelPicker")
  override fun setIsShowIndoorLevelPicker(
    view: RNCNaverMapViewWrapper?,
    value: Boolean,
  ) = view.withMap {
    it.uiSettings.isIndoorLevelPickerEnabled = value
  }

  @ReactProp(name = "isShowLocationButton")
  override fun setIsShowLocationButton(
    view: RNCNaverMapViewWrapper?,
    value: Boolean,
  ) = view.withMapView {
    if (value) {
      it.setupLocationSource()
    }
    it.withMap { map ->
      map.uiSettings.isLocationButtonEnabled = value
    }
  }

  @ReactProp(name = "logoAlign")
  override fun setLogoAlign(
    view: RNCNaverMapViewWrapper?,
    value: String?,
  ) = view.withMap {
    it.uiSettings.logoGravity =
      when (value) {
        "TopLeft" -> Gravity.TOP or Gravity.LEFT
        "TopRight" -> Gravity.TOP or Gravity.RIGHT
        "BottomRight" -> Gravity.BOTTOM or Gravity.RIGHT
        else -> Gravity.BOTTOM or Gravity.LEFT
      }
  }

  @ReactProp(name = "logoMargin")
  override fun setLogoMargin(
    view: RNCNaverMapViewWrapper?,
    value: ReadableMap?,
  ) = view.withMapView {
    RectUtil.getRect(value, it.resources.displayMetrics.density, defaultValue = 0.0)?.run {
      it.withMap { map ->
        map.uiSettings.setLogoMargin(left, top, right, bottom)
      }
    }
  }

  @ReactProp(name = "extent")
  override fun setExtent(
    view: RNCNaverMapViewWrapper?,
    value: ReadableMap?,
  ) = view.withMap {
    value.getLatLngBoundsOrNull()?.run {
      it.extent = this
    }
  }

  @ReactProp(name = "isScrollGesturesEnabled")
  override fun setIsScrollGesturesEnabled(
    view: RNCNaverMapViewWrapper?,
    value: Boolean,
  ) = view.withMap { it.uiSettings.isScrollGesturesEnabled = value }

  @ReactProp(name = "isZoomGesturesEnabled")
  override fun setIsZoomGesturesEnabled(
    view: RNCNaverMapViewWrapper?,
    value: Boolean,
  ) = view.withMap { it.uiSettings.isZoomGesturesEnabled = value }

  @ReactProp(name = "isTiltGesturesEnabled")
  override fun setIsTiltGesturesEnabled(
    view: RNCNaverMapViewWrapper?,
    value: Boolean,
  ) = view.withMap { it.uiSettings.isTiltGesturesEnabled = value }

  @ReactProp(name = "isRotateGesturesEnabled")
  override fun setIsRotateGesturesEnabled(
    view: RNCNaverMapViewWrapper?,
    value: Boolean,
  ) = view.withMap { it.uiSettings.isRotateGesturesEnabled = value }

  @ReactProp(name = "isStopGesturesEnabled")
  override fun setIsStopGesturesEnabled(
    view: RNCNaverMapViewWrapper?,
    value: Boolean,
  ) = view.withMap { it.uiSettings.isStopGesturesEnabled = value }

  @ReactProp(name = "isUseTextureViewAndroid")
  override fun setIsUseTextureViewAndroid(
    view: RNCNaverMapViewWrapper?,
    value: Boolean,
  ) {
    // don't implement this
  }

  @ReactProp(name = "locale")
  override fun setLocale(
    view: RNCNaverMapViewWrapper?,
    value: String?,
  ) = view.withMap {
    if (value != null) {
      it.locale = Locale.forLanguageTag(value)
    }
  }

  @ReactProp(name = "clusters")
  override fun setClusters(
    view: RNCNaverMapViewWrapper?,
    value: ReadableMap?,
  ) = view.withMap { map ->
    if (value == null) {
      return@withMap
    }
    val propKey = value.getString("key") ?: ""

    if (propKey == lastClustersPropKey) {
      return@withMap
    }
    lastClustersPropKey = propKey

    // remove all at now
    clustererHolders.forEach { (_, clusterer) ->
      clusterer.onDetach()
    }
    clustererHolders.clear()

    val isLeafTapCallbackExist = value.getBoolean("isLeafTapCallbackExist")
    val isClusterTapCallbackExist = value.getBoolean("isClusterTapCallbackExist")

    value.getArray("clusters")?.toArrayList()?.filterIsInstance<Map<String, Any?>>()?.forEachIndexed { clusterIndex, it ->
      val clustererKey = it["key"] as String
      val hasClusterImage = it["hasImage"] as Boolean
      val clusterImage = it["image"] as? Map<*, *>
      val clusterCaption = it["caption"] as Map<*, *>
      val clusterWidth = it["width"] as? Double
      val clusterHeight = it["height"] as? Double
      val screenDistance = it["screenDistance"] as? Double
      val minZoom = it["minZoom"] as? Double
      val maxZoom = it["maxZoom"] as? Double
      val animate = it["animate"] as? Boolean
      val markers = (it["markers"] as? ArrayList<*>)?.filterIsInstance<Map<String, *>>() ?: listOf()
      val clusterDataHolder =
        RNCNaverMapClusterDataHolder(
          clusterWidth,
          clusterHeight,
          RNCNaverMapClusterCaption(
            usesDefaultText = clusterCaption["usesDefaultText"] as Boolean,
            text = clusterCaption["text"] as String,
            requestedWidth = (clusterCaption["requestedWidth"] as Number).toDouble(),
            align = (clusterCaption["align"] as Number).toInt(),
            offset = (clusterCaption["offset"] as Number).toDouble(),
            color = (clusterCaption["color"] as Number).toInt(),
            haloColor = (clusterCaption["haloColor"] as Number).toInt(),
            textSize = (clusterCaption["textSize"] as Number).toDouble(),
            minZoom = (clusterCaption["minZoom"] as Number).toDouble(),
            maxZoom = (clusterCaption["maxZoom"] as Number).toDouble(),
          ),
        )
      val onTapCluster: ((List<String>) -> Unit)? =
        if (isClusterTapCallbackExist) {
          { markerIdentifiers ->
            view?.let { wrapper ->
              wrapper.reactContext.emitEvent(wrapper.id) { surfaceId, reactTag ->
                NaverMapClusterTapEvent(
                  surfaceId,
                  reactTag,
                  clusterIndex,
                  markerIdentifiers,
                )
              }
            }
          }
        } else {
          null
        }

      val clustererBuilder =
        Clusterer
          .ComplexBuilder<RNCNaverMapClusterKey>()
          .clusterMarkerUpdater(RNCNaverMapClusterMarkerUpdater(clusterDataHolder, onTapCluster))
          .leafMarkerUpdater(RNCNaverMapLeafMarkerUpdater())
          .also { cluster ->
            if (isClusterTapCallbackExist) {
              cluster.tagMergeStrategy(RNCNaverMapClusterTagMergeStrategy())
            }
            if (screenDistance != null) {
              cluster.thresholdStrategy(DefaultThresholdStrategy(screenDistance))
              cluster.maxScreenDistance(screenDistance)
            }
            if (minZoom != null) {
              cluster.minClusteringZoom(max(minZoom.toInt(), 1))
            }
            if (maxZoom != null) {
              cluster.maxClusteringZoom(min(maxZoom.toInt(), 20))
            }
            if (animate != null) {
              cluster.animationDuration(if (animate) Clusterer.DEFAULT_ANIMATION_DURATION_MILLIS else 0)
            }
          }

      val keyPairs =
        markers.associate { marker ->
          val identifier = marker["identifier"] as String
          val latitude = marker["latitude"] as Double
          val longitude = marker["longitude"] as Double
          val image = marker["image"] as? Map<*, *>
          val width = marker["width"] as? Double
          val height = marker["height"] as? Double

          RNCNaverMapClusterKey(
            RNCNaverMapLeafMarkerHolder(
              identifier,
              latlng = LatLng(latitude, longitude),
              context = reactAppContext,
              image,
              width,
              height,
              onTapLeaf =
                if (isLeafTapCallbackExist) {
                  {
                    view?.let { wrapper ->
                      wrapper.reactContext.emitEvent(wrapper.id) { surfaceId, reactTag ->
                        NaverMapClusterLeafTapEvent(
                          surfaceId,
                          reactTag,
                          identifier,
                        )
                      }
                    }
                  }
                } else {
                  null
                },
            ),
          ) to
            if (isClusterTapCallbackExist) {
              RNCNaverMapClusterTag(listOf(identifier))
            } else {
              null
            }
        }

      val clusterer = clustererBuilder.build()
      clusterer.addAll(keyPairs)
      val dataHolder =
        RNCNaverMapLeafDataHolder(
          clustererKey,
          clusterer,
          reactAppContext,
          keyPairs.map { pair -> pair.key.holder },
          clusterDataHolder,
        )
      clustererHolders[clustererKey] = dataHolder
      dataHolder.attach(map, hasClusterImage, clusterImage) {
        clustererHolders[clustererKey] === dataHolder
      }
    }
  }

  @ReactProp(name = "fpsLimit")
  override fun setFpsLimit(
    view: RNCNaverMapViewWrapper?,
    value: Int,
  ) {
    // noop
  }

  @ReactProp(name = "locationOverlay")
  override fun setLocationOverlay(
    view: RNCNaverMapViewWrapper?,
    value: ReadableMap?,
  ) = view.withMapView { mapView ->
    mapView.withMap { map ->
      value?.let { v ->
        val o = map.locationOverlay
        o.isVisible = v.getBoolean("isVisible")
        v.getMap("position")?.getLatLng()?.let { o.position = it }
        v.getDoubleOrNull("bearing")?.let { o.bearing = it.toFloat() }
        v.getMap("image")?.let { mapView.setLocationOverlayImage(it) }
        v.getDoubleOrNull("imageWidth")?.let { o.iconWidth = it.px }
        v.getDoubleOrNull("imageHeight")?.let { o.iconHeight = it.px }
        v.getMap("anchor")?.let { o.anchor = PointF(it.getDouble("x").toFloat(), it.getDouble("y").toFloat()) }
        v.getMap("subImage")?.let { mapView.setLocationOverlaySubImage(it) }
        v.getDoubleOrNull("subImageWidth")?.let { o.subIconWidth = it.px }
        v.getDoubleOrNull("subImageHeight")?.let { o.subIconHeight = it.px }
        v.getMap("subAnchor")?.let { o.subAnchor = PointF(it.getDouble("x").toFloat(), it.getDouble("y").toFloat()) }
        v.getDoubleOrNull("circleRadius")?.let { o.circleRadius = it.px }
        v.getIntOrNull("circleColor")?.let { o.circleColor = it }
        v.getDoubleOrNull("circleOutlineWidth")?.let { o.circleOutlineWidth = it.px }
        v.getIntOrNull("circleOutlineColor")?.let { o.circleOutlineColor = it }
      }
    }
  }

  @ReactProp(name = "customStyleId")
  override fun setCustomStyleId(
    view: RNCNaverMapViewWrapper?,
    value: String?,
  ) = view.withMap { map ->
    view?.let { wrapper ->
      if (!value.isNullOrEmpty()) {
        map.setCustomStyleId(
          value,
          object : NaverMap.OnCustomStyleLoadCallback {
            override fun onCustomStyleLoaded() {
              wrapper.reactContext.emitEvent(wrapper.id) { surfaceId, reactTag ->
                NaverMapCustomStyleLoadedEvent(surfaceId, reactTag)
              }
            }

            override fun onCustomStyleLoadFailed(exception: Exception) {
              val message = exception.message ?: "Unknown error occurred while loading custom style"
              wrapper.reactContext.emitEvent(wrapper.id) { surfaceId, reactTag ->
                NaverMapCustomStyleLoadFailedEvent(surfaceId, reactTag, message)
              }
            }
          },
        )
      } else {
        // Clear custom style when value is null or empty
        map.setCustomStyleId(null, null)
      }
    }
  }

  // endregion

  // region COMMANDS
  override fun takeSnapshot(
    view: RNCNaverMapViewWrapper?,
    showControls: Boolean,
  ) = view.withMapView {
    it.takeSnapshot(showControls)
  }

  override fun screenToCoordinate(
    view: RNCNaverMapViewWrapper?,
    x: Double,
    y: Double,
  ) = view.withMap { map ->
    view?.let { wrapper ->
      val coord =
        map.projection.fromScreenLocation(
          PointF(PixelUtil.toPixelFromDIP(x), PixelUtil.toPixelFromDIP(y)),
        )
      wrapper.reactContext.emitEvent(wrapper.id) { surfaceId, reactTag ->
        NaverMapScreenToCoordinateEvent(
          surfaceId,
          reactTag,
          coord.isValid,
          if (coord.isValid) coord.latitude else .0,
          if (coord.isValid) coord.longitude else .0,
        )
      }
    }
  }

  override fun coordinateToScreen(
    view: RNCNaverMapViewWrapper?,
    latitude: Double,
    longitude: Double,
  ) = view.withMap { map ->
    view?.let { wrapper ->
      val coord = map.projection.toScreenLocation(LatLng(latitude, longitude))
      val isValid = !coord.x.isNaN() && !coord.y.isNaN()
      wrapper.reactContext.emitEvent(wrapper.id) { surfaceId, reactTag ->
        NaverMapCoordinateToScreenEvent(
          surfaceId,
          reactTag,
          isValid,
          if (isValid) coord.x.dp.toDouble() else .0,
          if (isValid) coord.y.dp.toDouble() else .0,
        )
      }
    }
  }

  override fun animateCameraTo(
    view: RNCNaverMapViewWrapper?,
    latitude: Double,
    longitude: Double,
    duration: Int,
    easing: Int,
    pivotX: Double,
    pivotY: Double,
    zoom: Double,
  ) = view.withMap {
    val update =
      if (isValidNumber(zoom)) {
        CameraUpdate.scrollAndZoomTo(
          LatLng(
            latitude,
            longitude,
          ),
          zoom,
        )
      } else {
        CameraUpdate.scrollTo(LatLng(latitude, longitude))
      }

    update
      .animate(CameraAnimationUtil.numberToCameraAnimationEasing(easing), duration.toLong())
      .pivot(
        PointF(pivotX.toFloat(), pivotY.toFloat()),
      ).run {
        it.moveCamera(this)
      }
  }

  override fun animateCameraBy(
    view: RNCNaverMapViewWrapper?,
    x: Double,
    y: Double,
    duration: Int,
    easing: Int,
    pivotX: Double,
    pivotY: Double,
  ) = view.withMap {
    CameraUpdate
      .scrollBy(
        PointF(
          x.px.toFloat(),
          y.px.toFloat(),
        ),
      ).animate(CameraAnimationUtil.numberToCameraAnimationEasing(easing), duration.toLong())
      .pivot(
        PointF(pivotX.toFloat(), pivotY.toFloat()),
      ).run {
        it.moveCamera(this)
      }
  }

  override fun animateRegionTo(
    view: RNCNaverMapViewWrapper?,
    latitude: Double,
    longitude: Double,
    latitudeDelta: Double,
    longitudeDelta: Double,
    duration: Int,
    easing: Int,
    pivotX: Double,
    pivotY: Double,
  ) = view.withMap {
    CameraUpdate
      .fitBounds(
        LatLngBounds(
          LatLng(latitude, longitude),
          LatLng(latitude + latitudeDelta, longitude + longitudeDelta),
        ),
      ).animate(CameraAnimationUtil.numberToCameraAnimationEasing(easing), duration.toLong())
      .pivot(
        PointF(pivotX.toFloat(), pivotY.toFloat()),
      ).run {
        it.moveCamera(this)
      }
  }

  override fun cancelAnimation(view: RNCNaverMapViewWrapper?) =
    view.withMap {
      it.cancelTransitions()
    }

  override fun setLocationTrackingMode(
    view: RNCNaverMapViewWrapper?,
    mode: String?,
  ) = view.withMapView { mapView ->
    mapView.withMap { map ->
      val trackingMode =
        when (mode) {
          "NoFollow" -> LocationTrackingMode.NoFollow
          "Follow" -> LocationTrackingMode.Follow
          "Face" -> LocationTrackingMode.Face
          else -> LocationTrackingMode.None
        }

      if (trackingMode != LocationTrackingMode.None) {
        mapView.setupLocationSource()
      }

      map.locationTrackingMode = trackingMode
    }
  }

  override fun showInfoWindow(
    view: RNCNaverMapViewWrapper?,
    infoWindowId: String?,
    latitude: Double,
    longitude: Double,
  ) = view.withMap { map ->
    if (infoWindowId == null) return@withMap

    val infoWindow = infoWindowRegistry.get(infoWindowId) ?: return@withMap

    infoWindow.position = LatLng(latitude, longitude)
    infoWindow.open(map)
  }

  override fun hideInfoWindow(
    view: RNCNaverMapViewWrapper?,
    infoWindowId: String?,
  ) = view.withMap { map ->
    if (infoWindowId == null) return@withMap

    val infoWindow = infoWindowRegistry.get(infoWindowId) ?: return@withMap

    infoWindow.close()
  }

  companion object {
    const val NAME = "RNCNaverMapView"
  }
}
