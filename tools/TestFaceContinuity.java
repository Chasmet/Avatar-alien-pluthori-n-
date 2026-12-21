package fr.chk.alienlive;

/** Local JVM regression for changes of engine, location, distance and speed. */
public final class TestFaceContinuity {
    static FaceContinuity.Sample face(float x,float yaw,float opening){
        FaceContinuity.Sample f=new FaceContinuity.Sample();
        f.x=x;f.y=.47f;f.span=.23f;f.yaw=yaw;f.mouth=opening;
        return f;
    }
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        FaceContinuity follow=new FaceContinuity();
        FaceContinuity.Sample first=follow.accept(face(.45f,0f,.2f),100,true);
        check(first!=null,"initial face");
        check(follow.accept(face(.87f,28f,0f),133,false)==null,"passer-by during dropout");
        check(follow.accept(face(.45f,Float.NaN,0f),160,true)==null,"invalid pose");
        FaceContinuity.Sample swapped=follow.accept(face(.46f,30f,0f),166,false);
        check(swapped!=null && swapped.yaw>0f && swapped.yaw<15f,"switch without jump");
        check(swapped.mouth==0f,"closed consonant");
        check(first.yaw==0f && first.mouth==.2f,"previous snapshot");
        check(follow.accept(face(.42f,0f,.4f),165,true)==null,"late result");
        FaceContinuity.Sample back=follow.accept(face(.81f,-4f,.55f),750,true);
        check(back!=null && back.yaw==-4f,"new subject after timeout");
        check(FaceContinuity.blink(.35f,.31f)<.1f,"open eyes");
        check(FaceContinuity.blink(.85f,.05f)>.9f,"lid closure");
        check(FaceContinuity.jaw(-.05f,.75f,0f)==0f,"crossed lips");
        check(FaceContinuity.jaw(.015f,.22f,0f)>.04f,"small opening");
        check(FaceContinuity.jaw(.19f,.8f,0f)>.90f,"open vowel");
        follow.reset();
        follow.accept(face(.5f,0f,0f),1000,true);
        float squared=0f;
        for(int i=1;i<=120;i++){
            float v=follow.accept(face(.5f,i%2==0?1f:-1f,0f),1000+33*i,true).yaw;
            squared+=v*v;
        }
        check(squared/120f<.2f,"high-frequency yaw");
        for(int i=1;i<=4;i++)back=follow.accept(face(.51f,-18f,.18f),4960+33*i,true);
        check(back.yaw< -16f,"purposeful head turn");
        System.out.printf("OK: 120 frames, input jitter 1 deg, filtered %.3f deg, 132 ms turn %.2f deg%n",Math.sqrt(squared/120),back.yaw);
    }
}
