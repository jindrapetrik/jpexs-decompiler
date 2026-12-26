package tests
{
   public class TestThrowFinally
   {
      public function run():void
      {
         try
         {
            throw new Error("a");
         }
         catch(e:Error)
         {
            trace("caught");
         }
         finally
         {
            trace("finally");
         }
         trace("after");
      }
   }
}
