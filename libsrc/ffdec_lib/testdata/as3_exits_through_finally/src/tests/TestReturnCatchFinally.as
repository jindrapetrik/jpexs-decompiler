package tests
{
   public class TestReturnCatchFinally
   {
      public function run():*
      {
         try
         {
            trace("try");
            return 1;
         }
         catch(e:Error)
         {
            return 2;
         }
         finally
         {
            trace("finally");
         }
      }
   }
}
