package com.vasucabs.driver.app;

import android.content.Context;
import android.content.res.Configuration;
import java.util.Locale;

/** A driver choice, independent of the phone language and retained across logout. */
final class AppLanguage {
    private AppLanguage() {}
    static String normalize(String code){return "hi".equals(code)?"hi":"en";}
    static String code(Context context){return normalize(context.getSharedPreferences("driver-settings",Context.MODE_PRIVATE).getString("language","en"));}
    static void set(Context context,String code){context.getSharedPreferences("driver-settings",Context.MODE_PRIVATE).edit().putString("language",normalize(code)).apply();}
    static Locale locale(Context context){return Locale.forLanguageTag(code(context));}
    static String text(Context context,int resource,Object... args){return wrap(context).getString(resource,args);}
    static Context wrap(Context context){Configuration configuration=new Configuration(context.getResources().getConfiguration());Locale locale=locale(context);configuration.setLocale(locale);configuration.setLayoutDirection(locale);return context.createConfigurationContext(configuration);}
}
