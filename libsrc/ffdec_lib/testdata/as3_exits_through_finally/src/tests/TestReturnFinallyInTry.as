package tests
{
   public class TestReturnFinallyInTry
   {
      public function run():*
      {
         try
         {
            try
            {
               return 1;
            }
            finally
            {
               trace("finally");
            }
         }
         catch(e:Error)
         {
            trace("caught");
         }
         return 2;
      }
   }
}
