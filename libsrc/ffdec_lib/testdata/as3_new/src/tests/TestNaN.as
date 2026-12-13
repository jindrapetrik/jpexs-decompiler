package tests
{
	
	public class TestNaN
	{
		public function run(): void
		{
        
            var f:Function = function(val:Number = NaN, val2:Number = Infinity, val3:Number = Number.NEGATIVE_INFINITY):Number {
                var a:Number = NaN;
                var b:Number = Infinity;
                var c:Number = -Infinity;
  		    	return a;      
            }            
		}
	}
}
