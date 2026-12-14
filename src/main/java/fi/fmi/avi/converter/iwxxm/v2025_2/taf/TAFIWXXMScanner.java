package fi.fmi.avi.converter.iwxxm.v2025_2.taf;

import fi.fmi.avi.converter.ConversionHints;
import fi.fmi.avi.converter.ConversionIssue;
import fi.fmi.avi.converter.IssueList;
import fi.fmi.avi.converter.iwxxm.GenericReportProperties;
import fi.fmi.avi.converter.iwxxm.IWXXMNamespaceContext;
import fi.fmi.avi.converter.iwxxm.ReferredObjectRetrievalContext;
import fi.fmi.avi.converter.iwxxm.taf.*;
import fi.fmi.avi.converter.iwxxm.v2025_2.AbstractIWXXM20252Scanner;
import fi.fmi.avi.model.AviationCodeListUser;
import fi.fmi.avi.model.CloudLayer;
import fi.fmi.avi.model.SurfaceWind;
import fi.fmi.avi.model.taf.TAFAirTemperatureForecast;
import icao.iwxxm2025_2.*;

import javax.xml.namespace.QName;
import java.util.ArrayList;
import java.util.List;

import static fi.fmi.avi.converter.iwxxm.taf.TAFBaseForecastProperties.Name.TEMPERATURES;
import static fi.fmi.avi.converter.iwxxm.taf.TAFForecastProperties.Name.*;
import static fi.fmi.avi.converter.iwxxm.taf.TAFProperties.Name.*;

public class TAFIWXXMScanner extends AbstractIWXXM20252Scanner {
    public static List<ConversionIssue> collectTAFProperties(final TAFType input, final ReferredObjectRetrievalContext refCtx, final TAFProperties properties,
            final ConversionHints hints) {
        final IssueList issueList = new IssueList();

        final GenericReportProperties meta = new GenericReportProperties();
        issueList.addAll(AbstractIWXXM20252Scanner.collectReportMetadata(input, meta, hints));
        properties.set(TAFProperties.Name.REPORT_METADATA, meta);

        TAFScanningSupport.collectIssueTime(input.getIssueTime(), properties, issueList, refCtx);

        TAFScanningSupport.validPeriod(input.getValidPeriod(), refCtx).ifPresent(period -> properties.set(VALID_TIME, period));

        if (input.getAerodrome() != null) {
            buildAerodrome(input.getAerodrome().getAirportHeliport(), issueList, refCtx)//
                    .ifPresent(aerodrome -> properties.set(AERODROME, aerodrome));
        }

        final MeteorologicalAerodromeForecastPropertyType base = input.getBaseForecast();
        if (base != null) {
            if (base.getHref() == null && base.getNilReason().contains(AviationCodeListUser.CODELIST_VALUE_NIL_REASON_MISSING)) {
                return issueList;
            }
            TAFScanningSupport.resolveForecast(base, base.getHref(), MeteorologicalAerodromeForecastType.class, refCtx, issueList).ifPresent(forecast -> {
                final TAFBaseForecastProperties baseProperties = new TAFBaseForecastProperties();
                setTAFBaseForecastProperties(baseProperties, forecast, issueList, refCtx, hints);
                properties.set(BASE_FORECAST, baseProperties);
            });
        }

        final List<TAFChangeForecastProperties> changeForecasts = new ArrayList<>();
        for (final MeteorologicalAerodromeForecastPropertyType change : input.getChangeForecast()) {
            TAFScanningSupport.resolveForecast(change, change.getHref(), MeteorologicalAerodromeForecastType.class, refCtx, issueList).ifPresent(forecast -> {
                final TAFChangeForecastProperties changeProperties = new TAFChangeForecastProperties();
                setTAFChangeForecastProperties(changeProperties, forecast, refCtx, issueList, hints);
                changeForecasts.add(changeProperties);
            });
        }
        properties.set(CHANGE_FORECAST, changeForecasts);

        TAFScanningSupport.collectCancellation(input.isIsCancelReport(), input.getCancelledReportValidPeriod(), properties, issueList, refCtx);

        return issueList;
    }

    private static void setTAFBaseForecastProperties(final TAFBaseForecastProperties props, final MeteorologicalAerodromeForecastType input,
            final List<ConversionIssue> issueList, final ReferredObjectRetrievalContext refCtx, final ConversionHints hints) {
        if (!input.getTemperature().isEmpty()) {
            props.set(TEMPERATURES, input.getTemperature().stream()//
                    .map(type -> setTemperatures(type, refCtx))//
                    .collect(toImmutableList()));
        }

        final TAFForecastProperties forecastProperties = new TAFForecastProperties();
        setTAFForecastProperties(forecastProperties, input, issueList, refCtx, hints);
        props.set(TAFBaseForecastProperties.Name.FORECAST, forecastProperties);
    }

    private static void setTAFChangeForecastProperties(final TAFChangeForecastProperties props, final MeteorologicalAerodromeForecastType input,
            final ReferredObjectRetrievalContext refCtx, final List<ConversionIssue> issueList, final ConversionHints hints) {
        TAFScanningSupport.collectChangeForecastProperties(input.getPhenomenonTime(),
                input.getChangeIndicator() == null ? null : input.getChangeIndicator().value(), props, issueList, refCtx);

        final TAFForecastProperties forecastProperties = new TAFForecastProperties();

        setTAFForecastProperties(forecastProperties, input, issueList, refCtx, hints);

        props.set(TAFChangeForecastProperties.Name.FORECAST, forecastProperties);
    }

    private static void setTAFForecastProperties(final TAFForecastProperties props, final MeteorologicalAerodromeForecastType input,
            final List<ConversionIssue> issueList, final ReferredObjectRetrievalContext refCtx, final ConversionHints hints) {

        props.set(CLOUD_AND_VISIBILITY_OK, Boolean.TRUE.equals(input.isCloudAndVisibilityOK()));

        TAFScanningSupport.collectVisibility(input.getPrevailingVisibility(),
                input.getPrevailingVisibilityOperator() == null ? null : input.getPrevailingVisibilityOperator().value(), props);
        TAFScanningSupport.collectWeather(input.getWeather(), props, hints, issueList);

        if (input.getSurfaceWind() != null) {
            TAFScanningSupport.resolveForecast(input.getSurfaceWind(), input.getSurfaceWind().getHref(), AerodromeSurfaceWindForecastType.class,
                    refCtx, issueList).ifPresent(wind -> props.set(SURFACEWIND, setSurfaceWind(wind)));
        }

        if (input.getCloud() != null && hasNothingOfOperationalSignificance(input.getCloud().getNilReason())) {
            final TAFCloudForecastProperties prop = new TAFCloudForecastProperties();
            prop.set(TAFCloudForecastProperties.Name.NO_SIGNIFICANT_CLOUD, true);
            props.set(CLOUD_FORECAST, prop);
        } else if (input.getCloud() != null && input.getCloud().getNilReason().isEmpty()) {
            TAFScanningSupport.resolveForecast(input.getCloud(), input.getCloud().getHref(), AerodromeCloudForecastType.class, refCtx, issueList)
                    .ifPresent(cloud -> props.set(CLOUD_FORECAST, setCloudForecast(cloud, issueList, refCtx)));
        }
    }

    private static TAFAirTemperatureForecast setTemperatures(final AerodromeAirTemperatureForecastPropertyType input,
            final ReferredObjectRetrievalContext refCtx) {
        final AerodromeAirTemperatureForecastType forecast = input.getAerodromeAirTemperatureForecast();
        return TAFScanningSupport.temperatures(forecast.getMaximumAirTemperature(), forecast.getMaximumAirTemperatureTime(),
                forecast.getMinimumAirTemperature(), forecast.getMinimumAirTemperatureTime(), refCtx);
    }

    private static SurfaceWind setSurfaceWind(final AerodromeSurfaceWindForecastType forecast) {
        return TAFScanningSupport.surfaceWind(forecast.isVariableWindDirection(), forecast.getMeanWindDirection(), forecast.getMeanWindSpeed(),
                forecast.getMeanWindSpeedOperator() == null ? null : forecast.getMeanWindSpeedOperator().value(), forecast.getWindGustSpeed(),
                forecast.getWindGustSpeedOperator() == null ? null : forecast.getWindGustSpeedOperator().value());
    }

    private static TAFCloudForecastProperties setCloudForecast(final AerodromeCloudForecastType input, final List<ConversionIssue> issueList,
            final ReferredObjectRetrievalContext refCtx) {
        final TAFCloudForecastProperties prop = new TAFCloudForecastProperties();

        withNillableChild(input, input.getVerticalVisibility(), LengthWithNilReasonType.class,
                new QName(IWXXMNamespaceContext.getDefaultURI("iwxxm2025_2"), "verticalVisibility"), refCtx,
                value -> asNumericMeasure(value).ifPresent(measure -> prop.set(TAFCloudForecastProperties.Name.VERTICAL_VISIBILITY, measure)),
                nilReasons -> prop.set(TAFCloudForecastProperties.Name.VERTICAL_VISIBILITY_MISSING, true));
        prop.set(TAFCloudForecastProperties.Name.CLOUD_LAYER, setCloudLayers(input.getLayer(), issueList));

        if (!prop.contains(TAFCloudForecastProperties.Name.VERTICAL_VISIBILITY)
                && !prop.contains(TAFCloudForecastProperties.Name.VERTICAL_VISIBILITY_MISSING)
                && prop.getList(TAFCloudForecastProperties.Name.CLOUD_LAYER, CloudLayer.class).isEmpty()) {
            issueList.add(new ConversionIssue(ConversionIssue.Type.MISSING_DATA, "No vertical visibility or cloud layers in forecast"));
        }
        return prop;
    }

    private static List<CloudLayer> setCloudLayers(final List<CloudLayerPropertyType> input, final List<ConversionIssue> issues) {
        return input.stream().map(CloudLayerPropertyType::getCloudLayer)
                .map(layer -> TAFScanningSupport.cloudLayer(layer.getAmount(), layer.getBase(), layer.getCloudType(), issues))
                .collect(toImmutableList());
    }

}
