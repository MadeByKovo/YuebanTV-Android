package local.yueban.independent;

/** Exercise the historical state machine without exposing a batch UI in the APK. */
final class LegacyLearningFixture {
 static boolean start(RemoteLearningActivity activity,boolean extended){
  try{
   java.lang.reflect.Method method=RemoteLearningActivity.class.getDeclaredMethod("startLearning",boolean.class);
   method.setAccessible(true);
   method.invoke(activity,extended);
   return true;
  }catch(ReflectiveOperationException failure){throw new AssertionError(failure);}
 }
}
