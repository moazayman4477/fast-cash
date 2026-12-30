# Preserve Android entry points instantiated reflectively by the system and launchers.
-keep public class com.cashquick.ussd.integration.QuickTransferWidgetProvider {
    public <init>();
}
-keep public class com.cashquick.ussd.integration.WidgetActionActivity {
    public <init>();
}
-keep public class com.cashquick.ussd.integration.QuickTransferTileService {
    public <init>();
}
-keep public class com.cashquick.ussd.update.UpdateCheckJobService {
    public <init>();
}
-keep public class com.cashquick.ussd.update.UpdateInstallReceiver {
    public <init>();
}
