package tests
{
   public class TestBreakInCatch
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
                  break;
               }
               catch(e2:Error)
               {
                  trace("inner");
               }
               trace(e.message);
            }
         }
      }
   }
}
