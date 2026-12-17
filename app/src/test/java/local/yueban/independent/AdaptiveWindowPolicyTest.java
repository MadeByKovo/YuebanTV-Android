package local.yueban.independent;

import org.junit.Test;
import static org.junit.Assert.*;

public class AdaptiveWindowPolicyTest {
 private ResponsiveLayout window(int w,int h,float font,boolean folded){
  return new ResponsiveLayout(w,h,3,1f,font,folded);
 }
 @Test public void switchesBetweenFourWindowModes(){
  assertEquals(ResponsiveLayout.Mode.COMPACT,window(280,640,1,false).mode);
  assertEquals(ResponsiveLayout.Mode.PORTRAIT,window(393,820,1,false).mode);
  assertEquals(ResponsiveLayout.Mode.LANDSCAPE,window(820,393,1,false).mode);
  assertEquals(ResponsiveLayout.Mode.WIDE,window(840,720,1,false).mode);
 }
 @Test public void largeTextAndHalfFoldReevaluateColumnsAndPanes(){
  ResponsiveLayout wide=window(840,720,1,false);
  ResponsiveLayout enlarged=window(840,720,1.8f,false);
  assertTrue(wide.twoPane());
  assertFalse(enlarged.twoPane());
  assertTrue(enlarged.appColumns()<wide.appColumns());
  assertFalse(window(840,720,1,true).twoPane());
 }
 @Test public void densityConversionPreservesPolicyAndTinyBoundsStayPositive(){
  ResponsiveLayout dense=new ResponsiveLayout(1179,2460,3,3f,1f,false);
  assertEquals(393,dense.width);
  assertEquals(820,dense.height);
  assertEquals(window(393,820,1,false).appColumns(),dense.appColumns());
  ResponsiveLayout tiny=window(1,1,3,false);
  assertEquals(1,tiny.appColumns());
  assertTrue(tiny.contentWidth>0 && tiny.contentHeight>0);
 }
}
