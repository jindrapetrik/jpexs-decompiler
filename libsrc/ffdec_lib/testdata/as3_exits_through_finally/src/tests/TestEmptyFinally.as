package tests
{
   public class TestEmptyFinally
   {
      public function run():void
      {
         try
         {
            trace("try");
         }
         finally
         {
         }
         trace("after");
      }
   }
}
