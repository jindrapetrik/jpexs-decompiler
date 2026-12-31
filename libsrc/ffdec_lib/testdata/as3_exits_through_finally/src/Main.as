package
{
   import flash.display.Sprite;
   import tests.TestThrowFinally;
   import tests.TestReturnCatchFinally;
   import tests.TestEmptyFinally;
   import tests.TestReturnFinallyInTry;
   import tests.TestReturnTwoFinally;
   import tests.TestContinueTwoFinally;
   import tests.TestContinueInCatch;
   import tests.TestBreakInCatch;

   public class Main extends Sprite
   {
      public function Main()
      {
         new TestThrowFinally().run();
         new TestReturnCatchFinally().run();
         new TestEmptyFinally().run();
         new TestReturnFinallyInTry().run();
         new TestReturnTwoFinally().run();
         new TestContinueTwoFinally().run();
         new TestContinueInCatch().run();
         new TestBreakInCatch().run();
      }
   }
}
