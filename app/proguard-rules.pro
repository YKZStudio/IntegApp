# The developer overlay displays widget.javaClass.simpleName.
-keepnames class io.integapp.android.NativeWidget$*
-keepnames class * implements io.integapp.android.NativeWidget

# AndroidViewModelFactory constructs this model reflectively.
-keepclassmembers class io.integapp.android.LibraryModel {
    public <init>(android.app.Application);
}
