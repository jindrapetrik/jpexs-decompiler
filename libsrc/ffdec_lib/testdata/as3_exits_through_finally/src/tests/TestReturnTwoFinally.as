package tests
{
   public class TestReturnTwoFinally
   {
      public function run():*
      {
         var a:int = 5;
         if(a > 3)
         {
            try
            {
               try
               {
                  return 1;
               }
               finally
               {
                  trace("finally 1");
               }
            }
            finally
            {
               trace("finally 2");
            }
         }
         else
         {
            trace("else");
         }
         trace("after");
         for(var i:int = 0; i < 2; i++)
         {
            trace(i);
         }
         return 2;
      }
   }
}
