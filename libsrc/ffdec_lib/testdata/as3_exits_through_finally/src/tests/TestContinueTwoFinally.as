package tests
{
   public class TestContinueTwoFinally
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
                  trace("inner");
                  if(i == 1)
                  {
                     continue;
                  }
               }
               catch(e2:Error)
               {
                  continue;
               }
               finally
               {
                  if(i > 1)
                  {
                     trace("finally 1");
                  }
               }
               trace("after inner");
            }
            finally
            {
               trace("finally 2");
            }
            trace("after");
         }
      }
   }
}
