package tests
{
   public class TestContinueInCatch
   {
      public function run():void
      {
         for(var i:int = 0; i < 3; i++)
         {
            try
            {
               throw new Error("a");
            }
            catch(e:Error)
            {
               try
               {
                  continue;
               }
               catch(e2:Error)
               {
                  trace("inner");
               }
               finally
               {
                  trace("finally");
               }
               trace(e.message);
            }
         }
      }
   }
}
